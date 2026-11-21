"""API de ensayo de CMQ Salud, con catálogo y grupo compartido de prueba."""

import argparse
import json
import time
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit
from equipo import Equipo, ErrorEquipo


CATALOGO = Path(__file__).with_name("tipos-documento.json")
RUTA = "/tipos-documento"


def crear_handler(demora: float, escenario: str, equipo=None):
    class CatalogoHandler(BaseHTTPRequestHandler):
        def do_GET(self):
            ruta = urlsplit(self.path).path
            if ruta == "/equipo":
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
            self.atender_equipo(urlsplit(self.path).path)

        def do_PUT(self):
            self.atender_equipo(urlsplit(self.path).path)

        def do_DELETE(self):
            self.atender_equipo(urlsplit(self.path).path)

        def leer_json(self):
            try:
                longitud = int(self.headers.get("Content-Length", "0"))
                if not 0 < longitud <= 32_768:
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
                    case "POST", "/equipo/integrantes":
                        self.enviar(HTTPStatus.CREATED, equipo.unirse(self.leer_json()))
                    case "PUT", "/equipo/presencia":
                        equipo.presencia(autorizacion, self.leer_json())
                        self.enviar(HTTPStatus.NO_CONTENT)
                    case "POST", "/equipo/mensajes":
                        self.enviar(HTTPStatus.OK, equipo.enviar(autorizacion, self.leer_json()))
                    case "DELETE", "/equipo/integrantes/yo":
                        equipo.salir(autorizacion)
                        self.enviar(HTTPStatus.NO_CONTENT)
                    case _:
                        self.enviar(HTTPStatus.NOT_FOUND, {"mensaje": "Ruta no encontrada"})
            except ErrorEquipo as error:
                self.enviar(error.estado, {"mensaje": str(error)})

        def enviar(self, estado: HTTPStatus, datos=None):
            contenido = b"" if datos is None else json.dumps(datos, ensure_ascii=False).encode("utf-8")
            self.send_response(estado)
            if contenido:
                self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(contenido)))
            self.end_headers()
            try:
                self.wfile.write(contenido)
            except (BrokenPipeError, ConnectionResetError):
                return

    return CatalogoHandler


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--demora", type=float, default=0.8, help="Demora de la respuesta en segundos.")
    parser.add_argument("--escenario", choices=("ok", "error"), default="ok", help="Responde HTTP 200 o 503.")
    parser.add_argument("--equipo-db", type=Path, default=Path(__file__).with_name("equipo.sqlite3"))
    parser.add_argument("--invitaciones", type=int, default=0, help="Cantidad de invitaciones de prueba (0 a 10).")
    args = parser.parse_args()
    if not 0 <= args.demora <= 5:
        parser.error("La demora debe estar entre 0 y 5 segundos.")
    if not 0 <= args.invitaciones <= 10:
        parser.error("Indica entre 0 y 10 invitaciones.")
    equipo = Equipo(args.equipo_db) if args.invitaciones or args.equipo_db.exists() else None
    with ThreadingHTTPServer(("127.0.0.1", 8765), crear_handler(args.demora, args.escenario, equipo)) as servidor:
        print(f"GET http://127.0.0.1:8765{RUTA} · escenario {args.escenario}", flush=True)
        if equipo:
            for codigo in equipo.invitar(args.invitaciones):
                print(f"Invitación (vence en 20 min) {codigo}", flush=True)
        try:
            servidor.serve_forever()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
