"""Formatos y límites de archivos documentales del piloto."""
from http import HTTPStatus

from equipo import ErrorEquipo


MAX_ADJUNTOS = 8
MAX_BYTES = 8 * 1024 * 1024
MAX_PUBLICACION = (MAX_BYTES + 2) // 3 * 4 + 32_768


def mime_archivo(datos: bytes) -> str:
    if datos.startswith(b"%PDF-"):
        return "application/pdf"
    if datos.startswith(b"\xff\xd8\xff"):
        return "image/jpeg"
    if datos.startswith(b"\x89PNG\r\n\x1a\n"):
        return "image/png"
    if datos[:4] == b"RIFF" and datos[8:12] == b"WEBP":
        return "image/webp"
    if datos.startswith((b"GIF87a", b"GIF89a")):
        return "image/gif"
    if datos[4:8] == b"ftyp" and datos[8:12] in {b"heic", b"heix", b"mif1", b"hevc"}:
        return "image/heif"
    raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "El adjunto debe ser un PDF o una imagen compatible.")
