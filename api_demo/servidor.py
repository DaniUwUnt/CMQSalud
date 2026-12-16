"""API de ensayo de CMQ Salud, con catálogo y grupo compartido de prueba."""

import argparse
import json
import os
import re
import secrets
import ssl
import time
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlsplit
from cuentas_equipo import CuentasEquipo
from documentos import MAX_PUBLICACION
from documentos_en_linea import DocumentosEnLinea
from equipo import Equipo, ErrorEquipo, huella


CATALOGO = Path(__file__).with_name("tipos-documento.json")
RUTA = "/tipos-documento"


def crear_handler(
    demora: float, escenario: str, equipo=None, clave_administracion=None,
    acceso_directo=False, solo_cuentas_ficticias=False, pase_sala=None
):
    documentos = DocumentosEnLinea(equipo) if equipo is not None else None
    cuentas = (
        CuentasEquipo(equipo, clave_administracion, acceso_directo, solo_cuentas_ficticias)
        if equipo is not None else None
    )
    pase_esperado = huella(pase_sala) if pase_sala else None

    class CatalogoHandler(BaseHTTPRequestHandler):
        def parse_request(self):
            if not super().parse_request():
                return False
            if pase_esperado is None or secrets.compare_digest(huella(self.headers.get("X-CMQ-Pase", "")), pase_esperado):
                return True
            self.close_connection = True
            self.enviar(HTTPStatus.UNAUTHORIZED, {"mensaje": "Configura la invitación de la sala."})
            return False

        def do_GET(self):
            ruta = urlsplit(self.path).path
            if ruta == "/documentos" or ruta.startswith("/documentos/"):
                self.atender_documentos(ruta)
                return
            if ruta == "/equipo" or ruta.startswith("/equipo/"):
                self.atender_equipo(ruta)
                return
            if ruta != RUTA:
                self.enviar(HTTPStatus.NOT_FOUND, {"mensaje": "Ruta no encontrada"})
                return
            time.sleep(demora)
            if escenario == "error":
                self.enviar(HTTPStatus.SERVICE_UNAVAILABLE, {"mensaje": "Servicio de ensayo no disponible"})
                return
            try:
                datos = json.loads(CATALOGO.read_text(encoding="utf-8"))
            except (OSError, ValueError):
                self.enviar(HTTPStatus.INTERNAL_SERVER_ERROR, {"mensaje": "Revisa el JSON del catálogo"})
                return
            self.enviar(HTTPStatus.OK, datos)

        def do_POST(self):
            ruta = urlsplit(self.path).path
            if ruta == "/documentos" or ruta.startswith("/documentos/"):
                self.atender_documentos(ruta)
            else:
                self.atender_equipo(ruta)

        def do_PUT(self):
            self.atender_equipo(urlsplit(self.path).path)

        def do_DELETE(self):
            self.atender_equipo(urlsplit(self.path).path)

        def leer_json(self, maximo=32_768):
            try:
                longitud = int(self.headers.get("Content-Length", "0"))
                if longitud > maximo:
                    raise ErrorEquipo(HTTPStatus.REQUEST_ENTITY_TOO_LARGE, "La solicitud supera el tamaño permitido.")
                if longitud <= 0:
                    raise ValueError()
                datos = json.loads(self.rfile.read(longitud))
                if isinstance(datos, dict):
                    return datos
            except (ValueError, UnicodeError):
                pass
            raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Se esperaba un objeto JSON.")

        def atender_equipo(self, ruta):
            try:
                if equipo is None:
                    raise ErrorEquipo(HTTPStatus.NOT_FOUND, "Grupo compartido sin configurar.")
                autorizacion = self.headers.get("Authorization", "")
                match self.command, ruta:
                    case "GET", "/equipo":
                        self.enviar(HTTPStatus.OK, equipo.consultar(autorizacion))
                    case "GET", "/equipo/sesiones":
                        self.enviar(HTTPStatus.OK, cuentas.historial(autorizacion))
                    case "POST", "/equipo/sesiones":
                        resultado = cuentas.iniciar_sesion(self.leer_json(65_536))
                        if "vinculo" in resultado:
                            documentos.publicar_cambio()
                        self.enviar(HTTPStatus.CREATED, resultado)
                    case "PUT", "/equipo/cuentas":
                        cuentas.autorizar_administracion(autorizacion)
                        resultado = cuentas.publicar(autorizacion, self.leer_json(131_072))
                        documentos.publicar_cambio()
                        self.enviar(HTTPStatus.OK, resultado)
                    case "POST", "/equipo/integrantes":
                        integrante = cuentas.unirse(autorizacion, self.leer_json())
                        documentos.publicar_cambio()
                        self.enviar(HTTPStatus.CREATED, integrante)
                    case "PUT", "/equipo/presencia":
                        equipo.presencia(autorizacion, self.leer_json())
                        self.enviar(HTTPStatus.NO_CONTENT)
                    case "POST", "/equipo/mensajes":
                        self.enviar(HTTPStatus.OK, equipo.enviar(autorizacion, self.leer_json()))
                    case "DELETE", "/equipo/integrantes/yo":
                        equipo.salir(autorizacion)
                        documentos.publicar_cambio()
                        self.enviar(HTTPStatus.NO_CONTENT)
                    case _:
                        self.enviar(HTTPStatus.NOT_FOUND, {"mensaje": "Ruta no encontrada"})
            except ErrorEquipo as error:
                self.enviar(error.estado, {"mensaje": str(error)})

        def atender_documentos(self, ruta):
            try:
                if documentos is None:
                    raise ErrorEquipo(HTTPStatus.NOT_FOUND, "La mesa documental requiere una sala de prueba.")
                autorizacion = self.headers.get("Authorization", "")
                accion = re.fullmatch(r"/documentos/(\d{1,10})/acciones", ruta)
                archivo = re.fullmatch(r"/documentos/(\d{1,10})/adjuntos/(\d{1,10})", ruta)
                match self.command, ruta:
                    case "GET", "/documentos":
                        version = parse_qs(urlsplit(self.path).query).get("version", [""])[0]
                        datos = documentos.consultar(autorizacion, version[:60])
                        self.enviar(HTTPStatus.OK if datos is not None else HTTPStatus.NO_CONTENT, datos)
                    case "POST", ("/documentos" | "/documentos/sensibles"):
                        documentos.autorizar_carga_http(autorizacion)
                        datos = documentos.cargar(autorizacion, self.leer_json(MAX_PUBLICACION),
                                                  antecedente_sensible=ruta == "/documentos/sensibles")
                        self.enviar(HTTPStatus.CREATED, datos)
                    case "POST", _ if accion:
                        documentos.autorizar_carga_http(autorizacion)
                        documentos.actuar(autorizacion, int(accion.group(1)), self.leer_json(MAX_PUBLICACION))
                        self.enviar(HTTPStatus.NO_CONTENT)
                    case "GET", _ if archivo:
                        datos, mime = documentos.descargar(autorizacion, *(int(n) for n in archivo.groups()))
                        self.enviar_bytes(HTTPStatus.OK, datos, mime)
                    case _:
                        self.enviar(HTTPStatus.NOT_FOUND, {"mensaje": "Ruta no encontrada"})
            except ErrorEquipo as error:
                self.enviar(error.estado, {"mensaje": str(error)})

        def enviar(self, estado: HTTPStatus, datos=None):
            contenido = b"" if datos is None else json.dumps(datos, ensure_ascii=False).encode("utf-8")
            self.enviar_bytes(estado, contenido, "application/json; charset=utf-8")

        def enviar_bytes(self, estado, contenido, mime):
            self.send_response(estado)
            if mime and contenido:
                self.send_header("Content-Type", mime)
            self.send_header("X-Content-Type-Options", "nosniff")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(contenido)))
            try:
                self.end_headers()
                self.wfile.write(contenido)
            except ConnectionError:
                self.close_connection = True

    return CatalogoHandler


class ServidorTls(ThreadingHTTPServer):
    def __init__(self, direccion, handler, tls):
        self.tls = tls
        super().__init__(direccion, handler)

    def process_request_thread(self, request, client_address):
        request.settimeout(25)
        try:
            seguro = self.tls.wrap_socket(request, server_side=True)
        except OSError:
            self.close_request(request)
            return
        super().process_request_thread(seguro, client_address)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--demora", type=float, default=0.8, help="Demora de la respuesta en segundos.")
    parser.add_argument("--escenario", choices=("ok", "error"), default="ok", help="Responde HTTP 200 o 503.")
    parser.add_argument("--equipo-db", type=Path, default=Path(__file__).with_name("equipo.sqlite3"))
    parser.add_argument("--invitaciones", type=int, default=0, help="Cantidad de invitaciones de prueba (0 a 10).")
    parser.add_argument("--cupo", type=int, default=0, help="Genera una invitación común para esta cantidad de cuentas.")
    parser.add_argument("--administrar-cuentas", action="store_true", help="Genera un código privado para publicar las cuentas del piloto.")
    parser.add_argument("--codigo-administracion-archivo", type=Path,
                        help="Lee el código privado de un archivo protegido y lo mantiene entre reinicios.")
    parser.add_argument("--acceso-directo", action="store_true", help="Permite entrar al grupo con una cuenta habilitada en la sala.")
    parser.add_argument("--solo-cuentas-ficticias", action="store_true",
                        help="Limita la publicación a correos de prueba para una sala pública.")
    parser.add_argument("--puerto", type=int, default=8765, help="Puerto local. Usa 0 para elegir uno libre.")
    parser.add_argument("--certificado-tls", type=Path, help="Certificado PEM de la sala privada.")
    parser.add_argument("--clave-tls", type=Path, help="Clave privada PEM del certificado.")
    parser.add_argument("--pase-sala-archivo", type=Path, help="Exige un pase para todas las solicitudes de la sala.")
    args = parser.parse_args()
    if not 0 <= args.demora <= 5:
        parser.error("La demora debe estar entre 0 y 5 segundos.")
    if not 0 <= args.invitaciones <= 10:
        parser.error("Indica entre 0 y 10 invitaciones.")
    if not 0 <= args.puerto <= 65535:
        parser.error("Indica un puerto local válido.")
    if not 0 <= args.cupo <= 30:
        parser.error("Indica entre 1 y 30 cuentas por invitación común.")
    clave = None
    if args.administrar_cuentas:
        if args.codigo_administracion_archivo is not None:
            try:
                clave = args.codigo_administracion_archivo.read_text(encoding="utf-8").strip()
            except (OSError, UnicodeError):
                parser.error("No se pudo leer el archivo del código privado de administración.")
            if not clave or not clave.isascii() or any(c.isspace() for c in clave):
                parser.error("El archivo debe contener un código privado válido en una sola línea.")
        else:
            clave = os.environ.get("CMQ_CODIGO_ADMINISTRACION") or secrets.token_urlsafe(24)
    elif args.codigo_administracion_archivo is not None:
        parser.error("Usa --administrar-cuentas para habilitar la publicación de cuentas.")
    tls = None
    pase_sala = None
    if args.pase_sala_archivo:
        try:
            pase_sala = args.pase_sala_archivo.read_text(encoding="ascii").strip()
        except (OSError, UnicodeError):
            parser.error("No se pudo leer el pase de la sala.")
        if not re.fullmatch(r"[A-Za-z0-9_-]{43}", pase_sala):
            parser.error("El pase debe ser un valor aleatorio de 32 bytes codificado en Base64 URL.")
    if args.certificado_tls or args.clave_tls:
        if not (args.certificado_tls and args.clave_tls and pase_sala):
            parser.error("La sala HTTPS requiere certificado, clave TLS y archivo del pase.")
        try:
            tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            tls.minimum_version = ssl.TLSVersion.TLSv1_2
            tls.load_cert_chain(args.certificado_tls, args.clave_tls)
        except OSError:
            parser.error("Revisa los archivos del certificado y la clave TLS.")
    habilitar = args.invitaciones or args.cupo or clave or args.acceso_directo or args.equipo_db.exists()
    equipo = Equipo(args.equipo_db) if habilitar else None
    handler = crear_handler(args.demora, args.escenario, equipo, clave, args.acceso_directo,
                            args.solo_cuentas_ficticias, pase_sala)
    direccion = ("127.0.0.1", args.puerto)
    servidor = ServidorTls(direccion, handler, tls) if tls else ThreadingHTTPServer(direccion, handler)
    with servidor:
        protocolo = "https" if tls else "http"
        print(f"GET {protocolo}://127.0.0.1:{servidor.server_port}{RUTA} · escenario {args.escenario}", flush=True)
        if clave and args.codigo_administracion_archivo is None:
            print(f"Código privado de administración {clave}", flush=True)
        if equipo:
            for codigo in equipo.invitar(args.invitaciones):
                print(f"Invitación (vence en 20 min) {codigo}", flush=True)
            if args.cupo:
                codigo, = equipo.invitar(1, args.cupo)
                print(f"Invitación común para {args.cupo} cuentas (vence en 20 min) {codigo}", flush=True)
        try:
            servidor.serve_forever()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
