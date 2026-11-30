"""Emite invitaciones para una sala detrás de Cloudflare Access."""

import argparse
from base64 import urlsafe_b64encode
from contextlib import closing
from http.client import HTTPSConnection, HTTPException
import json
from pathlib import Path
import re
from tempfile import mkdtemp
from urllib.parse import urlsplit

from equipo import Equipo


def url_sala(entrada):
    partes = urlsplit(entrada.strip())
    host = partes.hostname or ""
    if (partes.scheme != "https" or partes.port not in (None, 443) or
            partes.username is not None or partes.password is not None or partes.query or partes.fragment or
            partes.path not in ("", "/") or not re.fullmatch(r"(?:[a-z0-9][a-z0-9-]*\.)+[a-z]{2,63}", host) or
            host.endswith((".trycloudflare.com", ".pinggy-free.link", ".pinggy.link", ".pinggy.online"))):
        raise ValueError("Usa la URL HTTPS del dominio con Cloudflare Access.")
    return f"https://{host}/"


def leer_credenciales(ruta):
    credenciales = json.loads(ruta.read_text(encoding="utf-8"))
    if not isinstance(credenciales, list) or not 1 <= len(credenciales) <= 10:
        raise ValueError("Incluye una credencial de Cloudflare Access por invitación, hasta diez.")
    clientes = set()
    for credencial in credenciales:
        if not isinstance(credencial, dict):
            raise ValueError("Cada credencial debe contener cliente y secreto.")
        cliente, secreto = credencial.get("cliente"), credencial.get("secreto")
        if (not isinstance(cliente, str) or not re.fullmatch(r"[A-Za-z0-9_-]{8,120}\.access", cliente) or
                not isinstance(secreto, str) or not re.fullmatch(r"[A-Za-z0-9_-]{16,256}", secreto)):
            raise ValueError("Revisa el identificador y el secreto de Cloudflare Access.")
        if cliente in clientes:
            raise ValueError("Usa una credencial de Cloudflare Access distinta por dispositivo.")
        clientes.add(cliente)
    return credenciales


def catalogo(origen, headers):
    with closing(HTTPSConnection(urlsplit(origen).hostname, timeout=12)) as conexion:
        conexion.request("GET", "/tipos-documento", headers=headers)
        respuesta = conexion.getresponse()
        datos = respuesta.read(65_536) if respuesta.status == 200 else b""
        return respuesta.status, datos


def comprobar_acceso(origen, pase, credenciales):
    acceso_sala = {"X-CMQ-Pase": pase}
    if catalogo(origen, acceso_sala)[0] not in (302, 303, 307, 401, 403):
        raise ValueError("Cloudflare Access debe bloquear la consulta sin credencial del dispositivo.")
    for indice, credencial in enumerate(credenciales, start=1):
        access = {"CF-Access-Client-Id": credencial["cliente"], "CF-Access-Client-Secret": credencial["secreto"]}
        if catalogo(origen, access)[0] != 401:
            raise ValueError("El servidor de CMQ Salud debe exigir el pase de la sala detrás de Cloudflare Access.")
        estado, datos = catalogo(origen, {**access, **acceso_sala})
        contenido = json.loads(datos) if estado == 200 else None
        if not isinstance(contenido, dict) or not isinstance(contenido.get("tipos"), list):
            raise ValueError(f"No se pudo abrir el catálogo con la credencial del dispositivo {indice}.")


def codificar(origen, invitacion, pase, credencial):
    datos = "\n".join((origen, invitacion, pase, credencial["cliente"], credencial["secreto"]))
    return "CMQ2." + urlsafe_b64encode(datos.encode("ascii")).decode("ascii").rstrip("=")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", required=True)
    parser.add_argument("--equipo-db", type=Path, required=True)
    parser.add_argument("--pase-sala-archivo", type=Path, required=True)
    parser.add_argument("--credenciales", type=Path, required=True, help="JSON privado con cliente y secreto por dispositivo.")
    parser.add_argument("--salida", type=Path, required=True, help="Carpeta privada existente donde guardar los códigos.")
    args = parser.parse_args()
    if not args.equipo_db.is_file() or not args.salida.is_dir():
        parser.error("Usa la base existente de la sala y una carpeta privada existente.")
    try:
        origen = url_sala(args.url)
        pase = args.pase_sala_archivo.read_text(encoding="ascii").strip()
        if not re.fullmatch(r"[A-Za-z0-9_-]{43}", pase):
            raise ValueError("Revisa el archivo del pase de la sala.")
        credenciales = leer_credenciales(args.credenciales)
        comprobar_acceso(origen, pase, credenciales)
        destino = Path(mkdtemp(prefix="invitaciones-", dir=args.salida))
        invitaciones = Equipo(args.equipo_db).invitar(len(credenciales))
        for indice, (invitacion, credencial) in enumerate(zip(invitaciones, credenciales, strict=True), start=1):
            archivo = destino / f"invitacion-{indice}.txt"
            archivo.write_text(codificar(origen, invitacion, pase, credencial), encoding="ascii")
            print(archivo)
    except (OSError, HTTPException):
        parser.error("Comprueba la conexión HTTPS y los archivos de la sala.")
    except ValueError as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
