from http import HTTPStatus
from base64 import b64encode
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from uuid import uuid4

from documentos import DocumentosGrupo
from equipo import Equipo, ErrorEquipo, ESCRITURA_SEGUNDOS, INVITACION_SEGUNDOS, PRESENCIA_SEGUNDOS


class EquipoTest(unittest.TestCase):
    def setUp(self):
        temporal = self.enterContext(TemporaryDirectory())
        self.ruta = Path(temporal) / "equipo.sqlite3"
        self.instante = 10_000
        self.equipo = Equipo(self.ruta, lambda: self.instante)

    def integrar(self, codigo, alias):
        return self.equipo.unirse({"codigo": codigo, "nombre": alias, "cargo": "Ficticio"})

    def test_perfil_actualizado_aparece_en_directorio_y_mensajes(self):
        primera, segunda = self.equipo.invitar(2)
        autor = self.integrar(primera, "Demo Uno")
        lector = self.integrar(segunda, "Demo Dos")
        auth_autor = "Bearer " + autor["token"]
        auth_lector = "Bearer " + lector["token"]
        foto = b64encode(bytes([255, 216, 255, 217])).decode()
        self.equipo.presencia(auth_autor, {"enLinea": True, "perfil": {
            "cargo": "Archivo de prueba", "rol": "ADMINISTRATIVO", "foto": foto,
        }})
        self.equipo.enviar(auth_autor, {"id": str(uuid4()), "texto": "Evidencia recibida"})
        grupo = self.equipo.consultar(auth_lector)
        miembro = next(i for i in grupo["miembros"] if i["id"] == autor["id"])
        self.assertEqual(foto, miembro["foto"])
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

    def test_compartir_permiso_con_adjunto_y_retirar_como_autor(self):
        codigo_a, codigo_b = self.equipo.invitar(2)
        autor = self.integrar(codigo_a, "Archivo")
        lector = self.integrar(codigo_b, "Turno")
        auth_a, auth_b = ["Bearer " + u["token"] for u in (autor, lector)]
        documentos = DocumentosGrupo(self.equipo)
        pdf = b"%PDF-1.4\n% prueba documental"
        datos = {"id": 1, "nombre": "Permiso ficticio", "tipo": "Permiso", "descripcion": "",
                 "estado": "Pendiente", "adjuntos": [{"nombre": "prueba.pdf", "datos": b64encode(pdf).decode()}]}
        documentos.publicar(auth_a, lambda: datos)
        documentos.publicar(auth_a, lambda: datos)
        copia, = documentos.consultar(auth_b)
        self.assertEqual("Archivo", copia["autor"])
        self.assertEqual((pdf, "application/pdf"), documentos.descargar(auth_b, autor["id"], 1, 0))
        with self.assertRaises(ErrorEquipo) as invitacion:
            documentos.descargar("", autor["id"], 1, 0)
        self.assertEqual(HTTPStatus.UNAUTHORIZED, invitacion.exception.estado)
        with self.assertRaises(ErrorEquipo) as sensible:
            documentos.publicar(auth_a, lambda: dict(datos, tipo="Licencia médica"))
        self.assertEqual(HTTPStatus.FORBIDDEN, sensible.exception.estado)
        documentos.retirar(auth_b, 1)
        self.assertEqual(1, len(documentos.consultar(auth_b)))
        documentos.retirar(auth_a, 1)
        self.assertEqual([], documentos.consultar(auth_b))
