from http import HTTPStatus
from base64 import b64encode
from hashlib import pbkdf2_hmac
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from uuid import uuid4

from equipo import Equipo, ErrorEquipo, ESCRITURA_SEGUNDOS, INVITACION_SEGUNDOS, PRESENCIA_SEGUNDOS
from cuentas_equipo import CuentasEquipo


ADMINISTRACION = "Bearer clave-privada-del-ensayo"
CLAVE = "Ensayo2026"
SALT = bytes(range(16))
VERIFICADOR = pbkdf2_hmac("sha256", CLAVE.encode(), SALT, 120_000)


def cuenta_prueba(nombre, rol="FUNCIONARIO", unidad="", sensible=False):
    identidad = str(uuid4())
    return dict(id=identidad, correo=identidad + "@cmq.test", nombre=nombre, cargo="Ficticio", rol=rol,
                unidad=unidad, accesoSensible=sensible, habilitada=True, salt=b64encode(SALT).decode(),
                claveHash=b64encode(VERIFICADOR).decode())


def verificar_cuenta(cuentas, cuenta):
    return "Bearer " + cuentas.iniciar_sesion({"correo": cuenta["correo"], "clave": CLAVE})["token"]


class EquipoTest(unittest.TestCase):
    def setUp(self):
        temporal = self.enterContext(TemporaryDirectory())
        self.ruta = Path(temporal) / "equipo.sqlite3"
        self.instante = 10_000
        self.equipo = Equipo(self.ruta, lambda: self.instante)
        self.cuentas = CuentasEquipo(self.equipo, ADMINISTRACION.removeprefix("Bearer "))

    def integrar(self, codigo, nombre, rol="FUNCIONARIO"):
        cuenta = cuenta_prueba(nombre, rol, "Operaciones")
        self.cuentas.publicar(ADMINISTRACION, {"cuentas": [cuenta]})
        return self.cuentas.unirse(verificar_cuenta(self.cuentas, cuenta), {"codigo": codigo})

    def test_perfil_actualizado_aparece_en_directorio_y_mensajes(self):
        primera, segunda = self.equipo.invitar(2)
        autor = self.integrar(primera, "Demo Uno", "ADMINISTRATIVO")
        lector = self.integrar(segunda, "Demo Dos")
        auth_autor = "Bearer " + autor["token"]
        auth_lector = "Bearer " + lector["token"]
        foto = b64encode(bytes([255, 216, 255, 217])).decode()
        self.equipo.presencia(auth_autor, {"enLinea": True, "perfil": {
            "cargo": "Cargo no verificado", "rol": "RECURSOS_HUMANOS", "foto": foto,
        }})
        self.equipo.enviar(auth_autor, {"id": str(uuid4()), "texto": "Evidencia recibida"})
        grupo = self.equipo.consultar(auth_lector)
        miembro = next(i for i in grupo["miembros"] if i["id"] == autor["id"])
        self.assertEqual(foto, miembro["foto"])
        self.assertEqual("Ficticio", miembro["cargo"])
        self.assertEqual("ADMINISTRATIVO", grupo["mensajes"][0]["rolAutor"])
        self.equipo.presencia(auth_autor, {"enLinea": True, "perfil": {
            "cargo": "Archivo de prueba", "rol": "ADMINISTRATIVO",
        }})
        actualizado = self.equipo.consultar(auth_lector)
        self.assertIsNone(next(i for i in actualizado["miembros"] if i["id"] == autor["id"])["foto"])

    def test_invitacion_es_de_un_uso_y_vence(self):
        primera, segunda = self.equipo.invitar(2)
        self.integrar(primera, "Demo Uno")
        with self.assertRaises(ErrorEquipo) as usada:
            self.integrar(primera, "Cuenta repetida")
        self.assertEqual(HTTPStatus.FORBIDDEN, usada.exception.estado)
        self.instante += INVITACION_SEGUNDOS + 1
        with self.assertRaises(ErrorEquipo) as vencida:
            self.integrar(segunda, "Cuenta fuera de plazo")
        self.assertEqual(HTTPStatus.FORBIDDEN, vencida.exception.estado)

    def test_invitacion_comun_identifica_las_cuentas_confirmadas(self):
        perfiles = [cuenta_prueba("Archivo", "ADMINISTRATIVO", "Operaciones"),
                    cuenta_prueba("Personas", "RECURSOS_HUMANOS"),
                    cuenta_prueba("Funcionario")]
        self.cuentas.publicar(ADMINISTRACION, {"cuentas": perfiles})
        codigo, = self.equipo.invitar(1, cupo=2)
        with self.assertRaises(ErrorEquipo) as sin_cuenta:
            self.cuentas.unirse("", {"codigo": codigo, "rol": "ADMINISTRADOR"})
        self.assertEqual(HTTPStatus.UNAUTHORIZED, sin_cuenta.exception.estado)
        sesiones = [verificar_cuenta(self.cuentas, perfil) for perfil in perfiles]
        primero = self.cuentas.unirse(sesiones[0], {"codigo": codigo, "rol": "RECURSOS_HUMANOS", "nombre": "Otro"})
        repetido = self.cuentas.unirse(sesiones[0], {"codigo": codigo})
        segundo = self.cuentas.unirse(sesiones[1], {"codigo": codigo})
        self.assertEqual(perfiles[0]["id"], primero["id"])
        self.assertEqual(primero["id"], repetido["id"])
        self.assertEqual(perfiles[1]["id"], segundo["id"])
        with self.assertRaises(ErrorEquipo) as sin_cupo:
            self.cuentas.unirse(sesiones[2], {"codigo": codigo})
        self.assertEqual(HTTPStatus.FORBIDDEN, sin_cupo.exception.estado)
        grupo = self.equipo.consultar("Bearer " + segundo["token"])
        self.assertEqual({"Archivo": "ADMINISTRATIVO", "Personas": "RECURSOS_HUMANOS"},
                         {p["nombre"]: p["rol"] for p in grupo["miembros"]})

    def test_solo_la_administracion_actualiza_y_bloquea_el_acceso(self):
        cuenta = cuenta_prueba("Titular")
        with self.assertRaises(ErrorEquipo) as sin_autorizacion:
            self.cuentas.publicar("Bearer otro", {"cuentas": [cuenta]})
        self.assertEqual(HTTPStatus.FORBIDDEN, sin_autorizacion.exception.estado)
        self.cuentas.publicar(ADMINISTRACION, {"cuentas": [cuenta]})
        with self.assertRaises(ErrorEquipo) as clave_invalida:
            self.cuentas.iniciar_sesion({"correo": cuenta["correo"], "clave": "Inválida2026"})
        self.assertEqual(HTTPStatus.UNAUTHORIZED, clave_invalida.exception.estado)
        codigo, = self.equipo.invitar(1)
        sesion = verificar_cuenta(self.cuentas, cuenta)
        persona = self.cuentas.unirse(sesion, {"codigo": codigo})
        auth = "Bearer " + persona["token"]
        cuenta["rol"] = "RECURSOS_HUMANOS"
        self.cuentas.publicar(ADMINISTRACION, {"cuentas": [cuenta]})
        self.assertEqual("RECURSOS_HUMANOS", self.equipo.consultar(auth)["miembros"][0]["rol"])
        cuenta["habilitada"] = False
        self.cuentas.publicar(ADMINISTRACION, {"cuentas": [cuenta]})
        with self.assertRaises(ErrorEquipo) as bloqueo:
            self.equipo.consultar(auth)
        self.assertEqual(HTTPStatus.UNAUTHORIZED, bloqueo.exception.estado)
        with self.assertRaises(ErrorEquipo) as anterior:
            self.cuentas.unirse(sesion, {"codigo": codigo})
        self.assertEqual(HTTPStatus.UNAUTHORIZED, anterior.exception.estado)

    def test_acceso_directo_necesita_sala_habilitada_y_cuenta_confirmada(self):
        rrhh = cuenta_prueba("Personas", "RECURSOS_HUMANOS")
        personal = cuenta_prueba("Titular")
        bloqueada = dict(cuenta_prueba("Suspendida"), habilitada=False)
        self.cuentas.publicar(ADMINISTRACION, {"cuentas": [rrhh, personal, bloqueada]})
        ingreso = {"correo": rrhh["correo"], "clave": CLAVE, "conectar": True}
        with self.assertRaises(ErrorEquipo) as requiere_invitacion:
            self.cuentas.iniciar_sesion(ingreso)
        self.assertEqual(HTTPStatus.FORBIDDEN, requiere_invitacion.exception.estado)

        directo = CuentasEquipo(self.equipo, ADMINISTRACION.removeprefix("Bearer "), acceso_directo=True)
        for correo in ("sin-publicar@cmq.test", bloqueada["correo"]):
            with self.assertRaises(ErrorEquipo) as no_autorizada:
                directo.iniciar_sesion(dict(ingreso, correo=correo))
            self.assertEqual(HTTPStatus.UNAUTHORIZED, no_autorizada.exception.estado)

        acceso = directo.iniciar_sesion(ingreso)
        revisor = acceso["vinculo"]
        self.assertEqual({
            "id": rrhh["id"], "nombre": rrhh["nombre"], "rol": "RECURSOS_HUMANOS",
            "unidad": rrhh["unidad"], "cargo": rrhh["cargo"],
        }, acceso["cuenta"])
        with self.assertRaises(ErrorEquipo) as clave_invalida:
            directo.iniciar_sesion(dict(ingreso, clave="Incorrecta123"))
        self.assertEqual(HTTPStatus.UNAUTHORIZED, clave_invalida.exception.estado)
        titular = directo.iniciar_sesion(dict(ingreso, correo=personal["correo"], rol="ADMINISTRADOR"))["vinculo"]
        self.assertEqual((rrhh["id"], personal["id"]), (revisor["id"], titular["id"]))
        grupo = self.equipo.consultar("Bearer " + titular["token"])
        self.assertEqual({"Personas": "RECURSOS_HUMANOS", "Titular": "FUNCIONARIO"},
                         {m["nombre"]: m["rol"] for m in grupo["miembros"]})
        with self.equipo.conexion() as db:
            self.assertEqual(0, db.execute("SELECT COUNT(*) FROM invitaciones").fetchone()[0])

    def test_login_con_invitaciones_individuales_y_reingreso(self):
        perfiles = [cuenta_prueba(nombre, rol) for nombre, rol in [
            ("Titular", "FUNCIONARIO"), ("Revisor", "RECURSOS_HUMANOS"), ("Gestión", "ADMINISTRADOR")
        ]]
        self.cuentas.publicar(ADMINISTRACION, {"cuentas": perfiles})
        primera, segunda, tercera, sin_usar = self.equipo.invitar(4)

        def ingresar(cuenta, codigo):
            return self.cuentas.iniciar_sesion({
                "correo": cuenta["correo"], "clave": CLAVE, "conectar": True, "invitacion": codigo,
            })

        self.assertEqual(perfiles[0]["id"], ingresar(perfiles[0], primera)["vinculo"]["id"])
        with self.assertRaises(ErrorEquipo) as cupo_ocupado:
            ingresar(perfiles[1], primera)
        self.assertEqual(HTTPStatus.FORBIDDEN, cupo_ocupado.exception.estado)
        self.assertIn("cupos", str(cupo_ocupado.exception))
        with self.assertRaisesRegex(ErrorEquipo, "no corresponde"):
            ingresar(perfiles[1], "de-otra-sala")
        self.assertEqual("RECURSOS_HUMANOS", ingresar(perfiles[1], segunda)["cuenta"]["rol"])
        self.assertEqual(perfiles[2]["id"], ingresar(perfiles[2], tercera)["vinculo"]["id"])

        self.instante += INVITACION_SEGUNDOS
        with self.assertRaises(ErrorEquipo) as vencido:
            ingresar(perfiles[2], sin_usar)
        self.assertEqual(HTTPStatus.FORBIDDEN, vencido.exception.estado)
        self.assertIn("venció", str(vencido.exception))
        self.assertEqual(perfiles[0]["id"], ingresar(perfiles[0], primera)["cuenta"]["id"])

    def test_historial_solo_de_la_cuenta_actual_y_20_ingresos(self):
        a, b = cuenta_prueba("Primera"), cuenta_prueba("Segunda")
        self.cuentas.publicar(ADMINISTRACION, {"cuentas": [a, b]})
        codigo_a, codigo_b = self.equipo.invitar(2)

        def conectar(cuenta, invitacion, dispositivo):
            resultado = self.cuentas.iniciar_sesion({
                "correo": cuenta["correo"], "clave": CLAVE, "conectar": True,
                "invitacion": invitacion, "dispositivo": dispositivo,
            })
            return "Bearer " + resultado["vinculo"]["token"]

        otra = conectar(b, codigo_b, "Móvil B")
        primera = conectar(a, codigo_a, "Anterior")
        for numero in range(21):
            actual = conectar(a, codigo_a, f"Móvil A {numero}")
        with self.assertRaises(ErrorEquipo):
            self.cuentas.historial(primera)
        registros = self.cuentas.historial(actual)
        self.assertEqual(20, len(registros))
        self.assertEqual("Móvil A 20", registros[0]["dispositivo"])
        self.assertEqual("Móvil A 1", registros[-1]["dispositivo"])
        self.assertEqual({"fecha", "dispositivo"}, set(registros[0]))
        self.assertEqual(["Móvil B"], [r["dispositivo"] for r in self.cuentas.historial(otra)])

    def test_publicacion_en_sala_ficticia_rechaza_el_lote_mixto(self):
        sala = CuentasEquipo(self.equipo, ADMINISTRACION.removeprefix("Bearer "),
                             acceso_directo=True, solo_cuentas_ficticias=True)
        ficticia = cuenta_prueba("Titular de prueba")
        externa = dict(cuenta_prueba("Cuenta de otro entorno"), correo="titular@cmq.test.dominio.cl")
        with self.assertRaises(ErrorEquipo) as rechazo:
            sala.publicar(ADMINISTRACION, {"cuentas": [ficticia, externa]})
        self.assertEqual(HTTPStatus.UNPROCESSABLE_ENTITY, rechazo.exception.estado)
        with self.equipo.conexion() as db:
            self.assertEqual(0, db.execute("SELECT COUNT(*) FROM cuentas_equipo").fetchone()[0])
        self.assertEqual({"total": 1}, sala.publicar(ADMINISTRACION, {"cuentas": [ficticia]}))
        ingreso = sala.iniciar_sesion({"correo": ficticia["correo"], "clave": CLAVE, "conectar": True})
        self.assertEqual(ficticia["id"], ingreso["cuenta"]["id"])

    def test_presencia_vence_y_aviso_de_salida_es_inmediato(self):
        codigo, = self.equipo.invitar(1)
        persona = self.integrar(codigo, "Demo Uno")
        auth = "Bearer " + persona["token"]
        self.assertFalse(self.equipo.consultar(auth)["miembros"][0]["enLinea"])
        self.equipo.presencia(auth, {"enLinea": True})
        self.assertTrue(self.equipo.consultar(auth)["miembros"][0]["enLinea"])
        self.instante += PRESENCIA_SEGUNDOS + 1
        self.assertFalse(self.equipo.consultar(auth)["miembros"][0]["enLinea"])
        self.equipo.presencia(auth, {"enLinea": True})
        self.equipo.presencia(auth, {"enLinea": False})
        self.assertFalse(self.equipo.consultar(auth)["miembros"][0]["enLinea"])

    def test_grupo_privado_compartido_y_mensaje_idempotente(self):
        primera, segunda = self.equipo.invitar(2)
        origen = self.integrar(primera, "Demo Uno")
        destino = self.integrar(segunda, "Demo Dos")
        auth_origen = "Bearer " + origen["token"]
        auth_destino = "Bearer " + destino["token"]
        mensaje = {"id": str(uuid4()), "texto": "Aviso de prueba", "autorId": destino["id"]}
        self.equipo.enviar(auth_origen, mensaje)
        self.equipo.enviar(auth_origen, mensaje)
        reiniciado = Equipo(self.ruta, lambda: self.instante)
        recibido, = reiniciado.consultar(auth_destino)["mensajes"]
        self.assertEqual(origen["id"], recibido["autorId"])
        self.assertEqual(mensaje["texto"], recibido["texto"])
        reiniciado.salir(auth_origen)
        with self.assertRaises(ErrorEquipo) as revocado:
            reiniciado.consultar(auth_origen)
        self.assertEqual(HTTPStatus.UNAUTHORIZED, revocado.exception.estado)

    def test_escritura_vence_y_citar_usa_el_mensaje_del_servidor(self):
        codigo_a, codigo_b = self.equipo.invitar(2)
        autor = self.integrar(codigo_a, "Archivo")
        lector = self.integrar(codigo_b, "Turno")
        auth_a, auth_b = ["Bearer " + u["token"] for u in (autor, lector)]
        self.equipo.presencia(auth_a, {"enLinea": True, "escribiendo": True})
        self.assertTrue(self.equipo.consultar(auth_b)["miembros"][0]["escribiendo"])
        self.instante += ESCRITURA_SEGUNDOS + 1
        self.assertFalse(self.equipo.consultar(auth_b)["miembros"][0]["escribiendo"])
        self.equipo.presencia(auth_a, {"enLinea": True, "escribiendo": True})
        original = str(uuid4())
        self.equipo.enviar(auth_a, {"id": original, "texto": "Primera línea"})
        self.assertFalse(self.equipo.consultar(auth_b)["miembros"][0]["escribiendo"])
        respuesta = {"id": str(uuid4()), "texto": "Respuesta",
                     "respuestaA": {"id": original, "autorId": autor["id"], "texto": "Texto inventado"}}
        grupo = self.equipo.enviar(auth_b, respuesta)
        self.assertEqual("Primera línea", grupo["mensajes"][0]["respuesta"]["texto"])
        self.assertEqual("Archivo", grupo["mensajes"][0]["respuesta"]["autor"])
        self.equipo.enviar(auth_b, respuesta)
        self.assertEqual(2, len(self.equipo.consultar(auth_a)["mensajes"]))
