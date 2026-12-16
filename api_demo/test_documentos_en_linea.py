from base64 import b64encode
from concurrent.futures import ThreadPoolExecutor
from http import HTTPStatus
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from uuid import uuid4

from documentos_en_linea import DocumentosEnLinea
from equipo import Equipo, ErrorEquipo
from cuentas_equipo import CuentasEquipo
from test_equipo import ADMINISTRACION, cuenta_prueba, verificar_cuenta


class DocumentosEnLineaTest(unittest.TestCase):
    def setUp(self):
        temporal = self.enterContext(TemporaryDirectory())
        self.equipo = Equipo(Path(temporal) / "piloto.sqlite3")
        self.mesa = DocumentosEnLinea(self.equipo)
        self.cuentas = CuentasEquipo(self.equipo, ADMINISTRACION.removeprefix("Bearer "))
        self.codigo, = self.equipo.invitar(1, cupo=8)
        self.rrhh, _ = self.unir("RECURSOS_HUMANOS", "Personas", sensibles=True)
        self.carga, _ = self.unir("ADMINISTRATIVO", "Archivo", "Operaciones")
        self.titular, self.id_titular = self.unir("FUNCIONARIO", "Titular", "Operaciones")
        self.otro, _ = self.unir("ADMINISTRATIVO", "Otra unidad", "Atención")
        self.jefe, _ = self.unir("JEFATURA", "Jefatura", "Operaciones")

    def unir(self, rol, alias, unidad="", sensibles=False):
        cuenta = cuenta_prueba(alias, rol, unidad, sensibles)
        self.cuentas.publicar(ADMINISTRACION, {"cuentas": [cuenta]})
        persona = self.cuentas.unirse(verificar_cuenta(self.cuentas, cuenta), {
            "codigo": self.codigo, "rol": "RECURSOS_HUMANOS",
        })
        return "Bearer " + persona["token"], persona["id"]

    def datos(self, tipo="Certificado"):
        return dict(tipo=tipo, nombre="Registro ficticio", descripcion="", titularId=self.id_titular,
                    operacion=str(uuid4()), adjuntos=[])

    def doc(self, actor=None):
        ficha, = self.mesa.consultar(actor or self.rrhh)["documentos"]
        return ficha["documento"]

    def accion(self, operacion, actor=None, **datos):
        doc = self.doc()
        self.mesa.actuar(actor or self.rrhh, doc["id"], dict(accion=operacion, revision=doc["fechaModificacion"], **datos))

    def test_certificado_se_registra_una_vez_y_notifica_a_lector_en_espera(self):
        anterior = self.mesa.consultar(self.rrhh)["version"]
        ajeno = self.mesa.consultar(self.otro)["version"]
        datos = self.datos()
        pdf = b"%PDF-1.4\n% respaldo ficticio"
        datos["adjuntos"] = [{"nombre": "prueba.pdf", "datos": b64encode(pdf).decode()}]
        with ThreadPoolExecutor(max_workers=1) as ejecutor:
            espera = ejecutor.submit(self.mesa.consultar, self.rrhh, anterior, 3)
            primero = self.mesa.cargar(self.carga, datos)
            self.assertEqual(primero, self.mesa.cargar(self.carga, datos))
            cambio = espera.result(timeout=4)
        ficha, = cambio["documentos"]
        self.assertTrue(ficha["revisar"])
        self.assertEqual("CREACIÓN", cambio["historial"][0]["accion"])
        doc = self.doc(self.titular)
        self.assertEqual(len(pdf), doc["adjuntos"][0]["bytes"])
        archivo = int(doc["adjuntos"][0]["uri"].rsplit("/", 1)[1])
        self.assertEqual((pdf, "application/pdf"), self.mesa.descargar(self.titular, doc["id"], archivo))
        self.assertEqual([], self.mesa.consultar(self.otro)["documentos"])
        self.assertIsNone(self.mesa.consultar(self.otro, ajeno, espera=0))
        with self.assertRaises(ErrorEquipo) as fuera_de_unidad:
            self.mesa.descargar(self.otro, doc["id"], archivo)
        self.assertEqual(HTTPStatus.FORBIDDEN, fuera_de_unidad.exception.estado)

    def test_rol_documental_proviene_de_la_cuenta(self):
        self.equipo.presencia(self.carga, {"enLinea": True, "perfil": {"cargo": "", "rol": "RECURSOS_HUMANOS"}})
        self.assertEqual("ADMINISTRATIVO", self.mesa.consultar(self.carga)["cuenta"]["rol"])
        self.mesa.cargar(self.carga, self.datos())
        for actor in (self.carga, self.jefe, self.titular):
            with self.assertRaises(ErrorEquipo) as sin_revision:
                self.accion("revisar", actor, estado="Aprobado", motivo="")
            self.assertEqual(HTTPStatus.FORBIDDEN, sin_revision.exception.estado)
        permiso = self.datos("Permiso")
        with self.assertRaises(ErrorEquipo):
            self.mesa.cargar(self.titular, self.datos())
        self.mesa.cargar(self.titular, permiso)

    def test_plazo_y_contrato_respetan_titular_y_compatibilidad(self):
        contrato = self.mesa.cargar(self.carga, dict(self.datos("Contrato"), gestion={"fechaLimite": 20800}))["id"]
        anexo = self.mesa.cargar(
            self.carga, dict(self.datos("Anexo laboral"), gestion={"contratoId": contrato, "fechaLimite": 20801})
        )["id"]
        certificado = self.mesa.cargar(
            self.carga, dict(self.datos("Certificado"), gestion={"fechaLimite": 20802})
        )["id"]
        otro_token, otro_id = self.unir("FUNCIONARIO", "Otra persona", "Operaciones")
        with self.assertRaises(ErrorEquipo):
            self.mesa.cargar(self.carga, dict(self.datos("Anexo laboral"), titularId=otro_id,
                                             gestion={"contratoId": contrato}))
        self.assertEqual([], self.mesa.consultar(otro_token)["documentos"])
        self.assertEqual([], self.mesa.consultar(self.otro)["documentos"])
        with self.assertRaises(ErrorEquipo):
            self.mesa.cargar(self.carga, dict(self.datos("Certificado"), gestion={"fechaLimite": "20802"}))
        docs = {f["documento"]["id"]: f["documento"] for f in self.mesa.consultar(self.titular)["documentos"]}
        self.assertEqual(20800, docs[contrato]["fechaLimite"])
        self.assertEqual(contrato, docs[anexo]["contratoId"])
        self.assertEqual(20801, docs[anexo]["fechaLimite"])
        self.assertEqual(20802, docs[certificado]["fechaLimite"])
        self.mesa.actuar(self.carga, anexo, dict(accion="corregir", revision=docs[anexo]["fechaModificacion"],
                                               nombre="Nueva versión del anexo", descripcion="", adjuntos=[]))
        cambio, = self.mesa.consultar(self.rrhh)["cambios"]
        self.assertEqual(contrato, cambio["propuesta"]["contratoId"])
        self.assertEqual(20801, cambio["propuesta"]["fechaLimite"])

    def test_historial_autorizado_no_se_trunca_en_cincuenta(self):
        for indice in range(53):
            id_doc = self.mesa.cargar(self.carga, dict(self.datos(), nombre=f"Documento {indice:02d}"))["id"]
            with self.equipo.conexion() as db:
                version = self.mesa.leer(db, id_doc)["fechaModificacion"]
            self.mesa.actuar(self.rrhh, id_doc, dict(accion="revisar", revision=version,
                                                   estado="Aprobado", motivo=""))
        movimientos = self.mesa.consultar(self.rrhh)["movimientos"]
        self.assertEqual(53, len(movimientos))
        self.assertEqual("Documento 00", movimientos[-1]["nombre"])
        self.assertEqual([], self.mesa.consultar(self.otro)["movimientos"])

    def test_retiro_con_motivo_y_avisos_segun_rol(self):
        segunda_rrhh, _ = self.unir("RECURSOS_HUMANOS", "Turno de personas")
        doc_id = self.mesa.cargar(self.carga, self.datos("Permiso"))["id"]
        self.accion("revisar", self.jefe, estado="Aprobado", motivo="")
        self.assertEqual("REVISIÓN", self.mesa.consultar(segunda_rrhh)["movimientos"][0]["accion"])
        motivo = "Falta el respaldo de prueba."
        self.accion("retirar", motivo=motivo)
        papelera = self.mesa.consultar(segunda_rrhh)
        retiro = papelera["historial"][0]
        self.assertEqual(motivo, retiro["motivoRetiro"])
        self.assertEqual(papelera["documentos"][0]["documento"]["deletedAt"], retiro["fecha"])
        for actor in (self.rrhh, segunda_rrhh, self.titular, self.carga, self.jefe):
            ficha = self.mesa.consultar(actor)
            self.assertEqual("ELIMINACIÓN", ficha["movimientos"][0]["accion"])
            self.assertFalse(ficha["movimientos"][0]["disponible"])
            self.assertNotIn("motivoRetiro", ficha["movimientos"][0])
        self.assertEqual([], self.mesa.consultar(self.otro)["movimientos"])
        self.accion("restaurar")
        restaurado = self.mesa.consultar(self.titular)["movimientos"][0]
        self.assertEqual(("RESTAURACIÓN", doc_id, True),
                         (restaurado["accion"], restaurado["documentoId"], restaurado["disponible"]))
        self.assertIsNone(self.mesa.consultar(self.titular)["historial"][1]["motivoRetiro"])

    def test_antecedentes_sensibles_y_purga_no_exponen_el_motivo(self):
        rrhh_sin_sensibles, _ = self.unir("RECURSOS_HUMANOS", "Recepción")
        doc_id = self.mesa.cargar(self.rrhh, self.datos("Licencia médica"))["id"]
        self.accion("retirar")
        self.assertIsNone(self.mesa.consultar(self.rrhh)["historial"][0]["motivoRetiro"])
        self.accion("borrar")
        movimientos = self.mesa.consultar(self.rrhh)["movimientos"]
        self.assertEqual(doc_id, movimientos[0]["documentoId"])
        self.assertEqual("PURGA MANUAL", movimientos[0]["accion"])
        self.assertEqual([], self.mesa.consultar(self.jefe)["movimientos"])
        self.assertEqual([], self.mesa.consultar(rrhh_sin_sensibles)["movimientos"])

    def test_revision_correccion_rectificacion_y_papelera_compartidas(self):
        self.mesa.cargar(self.carga, self.datos())
        previa = self.doc()["fechaModificacion"]
        self.accion("revisar", estado="Aprobado", motivo="")
        self.assertEqual("Aprobado", self.doc(self.titular)["estado"])
        with self.assertRaises(ErrorEquipo) as desactualizado:
            self.mesa.actuar(self.rrhh, self.doc()["id"], {"accion": "rectificar", "revision": previa, "motivo": "Cambió"})
        self.assertEqual(HTTPStatus.CONFLICT, desactualizado.exception.estado)
        self.accion("corregir", self.carga, nombre="Registro ajustado", descripcion="Actualizado", adjuntos=[])
        cambio, = self.mesa.consultar(self.rrhh)["cambios"]
        self.assertEqual("Registro ficticio", self.doc(self.titular)["nombre"])
        self.accion("revisar", estado="Aprobado", motivo="", cambioId=cambio["id"])
        self.assertEqual("Registro ajustado", self.doc(self.titular)["nombre"])
        self.accion("rectificar", motivo="Antecedente incompleto")
        self.assertEqual("Rechazado", self.doc(self.titular)["estado"])
        self.accion("retirar")
        self.assertEqual([], self.mesa.consultar(self.titular)["documentos"])
        self.assertIsNotNone(self.doc()["deletedAt"])
        with self.assertRaises(ErrorEquipo):
            self.accion("borrar")
        self.accion("restaurar")
        self.assertIsNone(self.doc(self.titular)["deletedAt"])
        self.assertEqual("RESTAURACIÓN", self.mesa.consultar(self.titular)["historial"][0]["accion"])

    def test_borrado_definitivo_autorizado_y_licencia_solo_estado(self):
        self.mesa.cargar(self.carga, self.datos())
        self.accion("retirar")
        self.accion("borrar")
        self.assertEqual([], self.mesa.consultar(self.rrhh)["documentos"])
        doc = self.datos("Licencia médica")
        doc["gestion"] = {"fechaLimite": 20800}
        doc["descripcion"] = "Observación de prueba reservada"
        doc["adjuntos"] = [{"nombre": "prueba.pdf", "datos": b64encode(b"%PDF-prueba").decode()}]
        self.mesa.cargar(self.rrhh, doc)
        reducido = self.doc(self.jefe)
        self.assertTrue(reducido["soloEstado"])
        self.assertIsNone(reducido["fechaLimite"])
        self.assertEqual(20800, self.doc()["fechaLimite"])
        self.assertEqual("", reducido["descripcion"])
        self.assertEqual([], reducido["adjuntos"])
        self.assertEqual([], self.mesa.consultar(self.jefe)["historial"])
        archivo = int(self.doc()["adjuntos"][0]["uri"].rsplit("/", 1)[1])
        with self.assertRaises(ErrorEquipo) as solo_estado:
            self.mesa.descargar(self.jefe, reducido["id"], archivo)
        self.assertEqual(HTTPStatus.FORBIDDEN, solo_estado.exception.estado)

    def test_certificado_marcado_conserva_tipo_y_restringe_archivo_y_movimientos(self):
        lector, _ = self.unir("ADMINISTRATIVO", "Archivo autorizado", "Operaciones", sensibles=True)
        rrhh_sin_permiso, _ = self.unir("RECURSOS_HUMANOS", "Recepción")
        antes = self.mesa.consultar(lector)["version"]
        datos = self.datos("Certificado")
        pdf = b"%PDF-1.4\n% material ficticio"
        datos["adjuntos"] = [{"nombre": "prueba.pdf", "datos": b64encode(pdf).decode()}]

        with self.assertRaises(ErrorEquipo) as denegado:
            self.mesa.cargar(self.carga, datos, antecedente_sensible=True)
        self.assertEqual(HTTPStatus.FORBIDDEN, denegado.exception.estado)

        with ThreadPoolExecutor(max_workers=1) as ejecutor:
            espera = ejecutor.submit(self.mesa.consultar, lector, antes, 3)
            registro = self.mesa.cargar(self.rrhh, datos, antecedente_sensible=True)
            self.assertEqual(registro, self.mesa.cargar(self.rrhh, datos, antecedente_sensible=True))
            cambio = espera.result(timeout=4)
        ficha, = cambio["documentos"]
        doc = ficha["documento"]
        self.assertEqual("Certificado", doc["tipo"])
        self.assertTrue(doc["antecedenteSensible"])
        self.assertEqual(registro["id"], doc["id"])

        with self.assertRaises(ErrorEquipo) as clasificacion_distinta:
            self.mesa.cargar(self.rrhh, datos)
        self.assertEqual(HTTPStatus.CONFLICT, clasificacion_distinta.exception.estado)
        archivo = int(doc["adjuntos"][0]["uri"].rsplit("/", 1)[1])
        self.assertEqual((pdf, "application/pdf"), self.mesa.descargar(lector, doc["id"], archivo))
        self.assertEqual(doc["id"], self.doc(self.titular)["id"])
        for actor in (self.carga, self.jefe, self.otro, rrhh_sin_permiso):
            vista = self.mesa.consultar(actor)
            self.assertEqual([], vista["documentos"])
            self.assertEqual([], vista["historial"])
            with self.assertRaises(ErrorEquipo) as sin_adjunto:
                self.mesa.descargar(actor, doc["id"], archivo)
            self.assertEqual(HTTPStatus.FORBIDDEN, sin_adjunto.exception.estado)

        self.accion("retirar", motivo="Movido a papelera en el ensayo")
        self.accion("borrar")
        self.assertEqual("PURGA MANUAL", self.mesa.consultar(self.rrhh)["movimientos"][0]["accion"])
        for actor in (self.carga, self.jefe, self.otro, rrhh_sin_permiso):
            self.assertEqual([], self.mesa.consultar(actor)["movimientos"])
