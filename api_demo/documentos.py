"""Copias documentales de prueba visibles para integrantes invitados."""
import binascii
from base64 import b64decode
from http import HTTPStatus

from equipo import ErrorEquipo, texto


TIPOS_COMPARTIBLES = {"Contrato", "Anexo laboral", "Certificado", "Permiso"}
MAX_ADJUNTOS = 8
MAX_BYTES = 8 * 1024 * 1024
MAX_PUBLICACION = (MAX_BYTES + 2) // 3 * 4 + 32_768
MAX_DOCUMENTOS = 60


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


class DocumentosGrupo:
    def __init__(self, equipo):
        self.equipo = equipo
        with equipo.conexion() as db:
            db.executescript("""
                CREATE TABLE IF NOT EXISTS documentos_grupo (
                    autor TEXT NOT NULL REFERENCES integrantes (id),
                    id INTEGER NOT NULL,
                    nombre TEXT NOT NULL,
                    tipo TEXT NOT NULL,
                    descripcion TEXT NOT NULL,
                    estado TEXT NOT NULL,
                    fecha INTEGER NOT NULL,
                    PRIMARY KEY (autor, id)
                );
                CREATE TABLE IF NOT EXISTS adjuntos_grupo (
                    autor TEXT NOT NULL,
                    documento INTEGER NOT NULL,
                    indice INTEGER NOT NULL,
                    nombre TEXT NOT NULL,
                    mime TEXT NOT NULL,
                    datos BLOB NOT NULL,
                    PRIMARY KEY (autor, documento, indice),
                    FOREIGN KEY (autor, documento) REFERENCES documentos_grupo (autor, id) ON DELETE CASCADE
                );
            """)

    def publicar(self, autorizacion, leer_datos):
        with self.equipo.conexion() as db:
            self.equipo.integrante(db, autorizacion)
        datos = leer_datos()
        identificador = datos.get("id")
        if type(identificador) is not int or not 1 <= identificador < 2**31:
            raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Identificador de documento inválido.")
        nombre = texto(datos, "nombre", 1, 200)
        tipo = texto(datos, "tipo", 1, 80)
        if tipo not in TIPOS_COMPARTIBLES:
            raise ErrorEquipo(HTTPStatus.FORBIDDEN, "El tipo de documento no se puede publicar en el grupo.")
        descripcion = texto(datos, "descripcion", 0, 5_000)
        estado = texto(datos, "estado", 1, 30)
        adjuntos = self.validar_adjuntos(datos.get("adjuntos"))
        with self.equipo.conexion() as db:
            db.execute("BEGIN IMMEDIATE")
            autor = self.equipo.integrante(db, autorizacion)
            existe = db.execute("SELECT 1 FROM documentos_grupo WHERE autor = ? AND id = ?",
                                (autor, identificador)).fetchone()
            if not existe and db.execute("SELECT COUNT(*) FROM documentos_grupo").fetchone()[0] >= MAX_DOCUMENTOS:
                raise ErrorEquipo(HTTPStatus.CONFLICT, "El grupo alcanzó el límite de copias de prueba.")
            db.execute("""
                INSERT INTO documentos_grupo (autor, id, nombre, tipo, descripcion, estado, fecha)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (autor, id) DO UPDATE SET nombre = excluded.nombre, tipo = excluded.tipo,
                    descripcion = excluded.descripcion, estado = excluded.estado, fecha = excluded.fecha
            """, (autor, identificador, nombre, tipo, descripcion, estado, int(self.equipo.ahora() * 1000)))
            db.execute("DELETE FROM adjuntos_grupo WHERE autor = ? AND documento = ?", (autor, identificador))
            db.executemany("""
                INSERT INTO adjuntos_grupo (autor, documento, indice, nombre, mime, datos) VALUES (?, ?, ?, ?, ?, ?)
            """, [(autor, identificador, indice, nombre_archivo, mime, contenido)
                  for indice, (nombre_archivo, mime, contenido) in enumerate(adjuntos)])

    @staticmethod
    def validar_adjuntos(adjuntos):
        if not isinstance(adjuntos, list) or len(adjuntos) > MAX_ADJUNTOS:
            raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Puedes compartir hasta 8 adjuntos.")
        total = 0
        resultado = []
        for adjunto in adjuntos:
            if not isinstance(adjunto, dict):
                raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "El adjunto no tiene un formato válido.")
            nombre = texto(adjunto, "nombre", 1, 180)
            try:
                contenido = b64decode(adjunto["datos"], validate=True)
            except (binascii.Error, KeyError, TypeError, ValueError):
                raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "El adjunto no tiene un formato válido.") from None
            total += len(contenido)
            if total > MAX_BYTES:
                raise ErrorEquipo(HTTPStatus.REQUEST_ENTITY_TOO_LARGE, "Los adjuntos superan 8 MB en total.")
            resultado.append((nombre, mime_archivo(contenido), contenido))
        return resultado

    def consultar(self, autorizacion):
        with self.equipo.conexion() as db:
            db.execute("BEGIN")
            self.equipo.integrante(db, autorizacion)
            filas = db.execute("""
                SELECT d.autor AS autorId, i.nombre AS autor, d.id, d.nombre, d.tipo, d.descripcion, d.estado, d.fecha
                FROM documentos_grupo d JOIN integrantes i ON i.id = d.autor ORDER BY d.fecha DESC, d.id DESC
            """).fetchall()
            resultado = []
            for doc in filas:
                archivos = db.execute("""
                    SELECT indice, nombre, mime, length(datos) AS bytes FROM adjuntos_grupo
                    WHERE autor = ? AND documento = ? ORDER BY indice
                """, (doc["autorId"], doc["id"]))
                resultado.append(dict(doc, adjuntos=[dict(a) for a in archivos]))
            return resultado

    def descargar(self, autorizacion, autor, documento, indice):
        with self.equipo.conexion() as db:
            db.execute("BEGIN")
            self.equipo.integrante(db, autorizacion)
            fila = db.execute("""
                SELECT datos, mime FROM adjuntos_grupo WHERE autor = ? AND documento = ? AND indice = ?
            """, (autor, documento, indice)).fetchone()
            if fila is None:
                raise ErrorEquipo(HTTPStatus.NOT_FOUND, "El adjunto ya no está compartido.")
            return fila["datos"], fila["mime"]

    def retirar(self, autorizacion, identificador):
        with self.equipo.conexion() as db:
            db.execute("BEGIN IMMEDIATE")
            autor = self.equipo.integrante(db, autorizacion)
            db.execute("DELETE FROM documentos_grupo WHERE autor = ? AND id = ?", (autor, identificador))
