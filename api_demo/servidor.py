"""API de ensayo de EA3. Sirve un catálogo ficticio por HTTP en el equipo local."""

import argparse
import json
import time
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit


CATALOGO = Path(__file__).with_name("tipos-documento.json")
RUTA = "/tipos-documento"


def crear_handler(demora: float, escenario: str):
    class CatalogoHandler(BaseHTTPRequestHandler):
        def do_GET(self):
            if urlsplit(self.path).path != RUTA:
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

        def enviar(self, estado: HTTPStatus, datos: dict):
            contenido = json.dumps(datos, ensure_ascii=False).encode("utf-8")
            self.send_response(estado)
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
    args = parser.parse_args()
    if not 0 <= args.demora <= 5:
        parser.error("La demora debe estar entre 0 y 5 segundos.")
    with ThreadingHTTPServer(("127.0.0.1", 8765), crear_handler(args.demora, args.escenario)) as servidor:
        print(f"GET http://127.0.0.1:8765{RUTA} · escenario {args.escenario}", flush=True)
        try:
            servidor.serve_forever()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
