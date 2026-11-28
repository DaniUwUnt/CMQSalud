"""Sala privada de demostración, con invitaciones individuales y presencia temporal."""

from contextlib import contextmanager
import json
from base64 import b64decode
from binascii import Error as ErrorBase64
from hashlib import sha256
from http import HTTPStatus
import secrets
import sqlite3
import time
import uuid


PRESENCIA_SEGUNDOS = 35
ESCRITURA_SEGUNDOS = 8
INVITACION_SEGUNDOS = 20 * 60
ROLES = {"ADMINISTRADOR", "FUNCIONARIO", "JEFATURA", "ADMINISTRATIVO", "RECURSOS_HUMANOS"}


class ErrorEquipo(Exception):
    def __init__(self, estado: HTTPStatus, mensaje: str):
        super().__init__(mensaje)
        self.estado = estado


def huella(texto: str) -> str:
    return sha256(texto.encode("utf-8")).hexdigest()


def texto(datos: dict, campo: str, minimo: int, maximo: int) -> str:
    valor = datos.get(campo)
    if isinstance(valor, str) and minimo <= len(valor.strip()) <= maximo:
        return valor.strip()
    raise ErrorEquipo(HTTPStatus.BAD_REQUEST, f"Revisa el campo {campo}.")


def perfil(datos: dict) -> tuple:
    cargo = texto(datos, "cargo", 0, 80)
    rol = datos.get("rol")
    foto = datos.get("foto")
    if rol is not None and (not isinstance(rol, str) or rol not in ROLES):
        raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Rol de equipo desconocido.")
    if foto is not None:
        try:
            if not isinstance(foto, str) or not 0 < len(foto) <= 16_384:
                raise ValueError()
            if not b64decode(foto, validate=True).startswith(b"\xff\xd8\xff"):
                raise ValueError()
        except (ValueError, ErrorBase64):
            raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Foto de perfil inválida.") from None
    return cargo, rol, foto


class Equipo:
    def __init__(self, ruta, ahora=time.time):
        self.ruta = ruta
        self.ahora = ahora
        with self.conexion() as db:
            db.executescript("""
                CREATE TABLE IF NOT EXISTS invitaciones (
                    codigo TEXT PRIMARY KEY,
                    vence REAL NOT NULL,
                    usada INTEGER NOT NULL DEFAULT 0
                );
                CREATE TABLE IF NOT EXISTS integrantes (
                    id TEXT PRIMARY KEY,
                    token TEXT UNIQUE,
                    nombre TEXT NOT NULL,
                    cargo TEXT NOT NULL,
                    rol TEXT,
                    foto TEXT,
                    presente_hasta REAL NOT NULL DEFAULT 0
                );
                CREATE TABLE IF NOT EXISTS mensajes (
                    orden INTEGER PRIMARY KEY,
                    id TEXT NOT NULL,
                    integrante TEXT NOT NULL REFERENCES integrantes (id),
                    texto TEXT NOT NULL,
                    fecha INTEGER NOT NULL,
                    UNIQUE (integrante, id)
                );
                CREATE TABLE IF NOT EXISTS invitaciones_documentales (
                    codigo TEXT PRIMARY KEY REFERENCES invitaciones (codigo),
                    rol TEXT NOT NULL,
                    unidad TEXT NOT NULL,
                    sensible INTEGER NOT NULL
                );
                CREATE TABLE IF NOT EXISTS integrantes_documentales (
                    id TEXT PRIMARY KEY REFERENCES integrantes (id),
                    rol TEXT NOT NULL,
                    unidad TEXT NOT NULL,
                    sensible INTEGER NOT NULL
                );
            """)
            db.execute("BEGIN IMMEDIATE")
            columnas = {fila["name"] for fila in db.execute("PRAGMA table_info(integrantes)")}
            if "rol" not in columnas:
                db.execute("ALTER TABLE integrantes ADD COLUMN rol TEXT")
            if "foto" not in columnas:
                db.execute("ALTER TABLE integrantes ADD COLUMN foto TEXT")
            if "escribe_hasta" not in columnas:
                db.execute("ALTER TABLE integrantes ADD COLUMN escribe_hasta REAL NOT NULL DEFAULT 0")
            columnas_mensaje = {fila["name"] for fila in db.execute("PRAGMA table_info(mensajes)")}
            if "respuesta" not in columnas_mensaje:
                db.execute("ALTER TABLE mensajes ADD COLUMN respuesta TEXT")

    @contextmanager
    def conexion(self):
        db = sqlite3.connect(self.ruta)
        try:
            db.row_factory = sqlite3.Row
            db.execute("PRAGMA foreign_keys = ON")
            with db:
                yield db
        finally:
            db.close()

    def invitar(self, cantidad: int, permiso: tuple[str, str, bool] | None = None) -> list[str]:
        if permiso is not None:
            rol, unidad, sensible = permiso
            if (rol not in ROLES or len(unidad) > 80 or
                    (rol in {"JEFATURA", "ADMINISTRATIVO"} and not unidad.strip()) or
                    (sensible and rol not in {"ADMINISTRATIVO", "RECURSOS_HUMANOS"})):
                raise ValueError("Revisa el rol, la unidad y el permiso de antecedentes sensibles.")
        codigos = [secrets.token_urlsafe(15) for _ in range(cantidad)]
        with self.conexion() as db:
            db.executemany("INSERT INTO invitaciones(codigo, vence) VALUES (?, ?)", [
                (huella(codigo), self.ahora() + INVITACION_SEGUNDOS) for codigo in codigos
            ])
            if permiso is not None:
                db.executemany("INSERT INTO invitaciones_documentales VALUES (?, ?, ?, ?)",
                               [(huella(codigo), rol, unidad.strip(), sensible) for codigo in codigos])
        return codigos

    def unirse(self, datos: dict) -> dict:
        codigo = texto(datos, "codigo", 1, 64)
        nombre = texto(datos, "nombre", 1, 60)
        cargo, rol, foto = perfil(datos)
        identidad = str(uuid.uuid4())
        token = secrets.token_urlsafe(32)
        with self.conexion() as db:
            usada = db.execute(
                "UPDATE invitaciones SET usada = 1 WHERE codigo = ? AND vence > ? AND usada = 0",
                (huella(codigo), self.ahora())
            )
            if usada.rowcount != 1:
                raise ErrorEquipo(HTTPStatus.FORBIDDEN, "Invitación inválida, vencida o usada.")
            db.execute("INSERT INTO integrantes (id, token, nombre, cargo, rol, foto) VALUES (?, ?, ?, ?, ?, ?)",
                       (identidad, huella(token), nombre, cargo, rol, foto))
            db.execute("""
                INSERT INTO integrantes_documentales (id, rol, unidad, sensible)
                SELECT ?, rol, unidad, sensible FROM invitaciones_documentales WHERE codigo = ?
            """, (identidad, huella(codigo)))
        return {"id": identidad, "token": token}

    def integrante(self, db, autorizacion: str) -> str:
        tipo, _, token = autorizacion.partition(" ")
        fila = None
        if tipo == "Bearer" and 1 <= len(token) <= 96:
            fila = db.execute("SELECT id FROM integrantes WHERE token = ?", (huella(token),)).fetchone()
        if fila is None:
            raise ErrorEquipo(HTTPStatus.UNAUTHORIZED, "Se necesita una invitación válida.")
        return fila["id"]

    def consultar(self, autorizacion: str) -> dict:
        with self.conexion() as db:
            db.execute("BEGIN")
            self.integrante(db, autorizacion)
            return self.grupo(db)

    def presencia(self, autorizacion: str, datos: dict):
        en_linea = datos.get("enLinea")
        escribiendo = datos.get("escribiendo", False)
        if not isinstance(en_linea, bool) or not isinstance(escribiendo, bool):
            raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Revisa el estado de presencia.")
        with self.conexion() as db:
            db.execute("BEGIN IMMEDIATE")
            identidad = self.integrante(db, autorizacion)
            ahora = self.ahora()
            vence = ahora + PRESENCIA_SEGUNDOS if en_linea else 0
            escribe_hasta = ahora + ESCRITURA_SEGUNDOS if en_linea and escribiendo else 0
            db.execute("UPDATE integrantes SET presente_hasta = ?, escribe_hasta = ? WHERE id = ?",
                       (vence, escribe_hasta, identidad))
            if "perfil" in datos:
                if not isinstance(datos["perfil"], dict):
                    raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Perfil de equipo inválido.")
                cargo, rol, foto = perfil(datos["perfil"])
                db.execute("UPDATE integrantes SET cargo = ?, rol = ?, foto = ? WHERE id = ?",
                           (cargo, rol, foto, identidad))

    def enviar(self, autorizacion: str, datos: dict) -> dict:
        identificador = texto(datos, "id", 36, 36)
        try:
            identificador = str(uuid.UUID(identificador))
        except ValueError:
            raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Identificador de mensaje incorrecto.") from None
        mensaje = texto(datos, "texto", 1, 500)
        with self.conexion() as db:
            db.execute("BEGIN IMMEDIATE")
            identidad = self.integrante(db, autorizacion)
            if db.execute("SELECT 1 FROM mensajes WHERE integrante = ? AND id = ?",
                          (identidad, identificador)).fetchone():
                return self.grupo(db)
            respuesta = self.buscar_respuesta(db, datos.get("respuestaA"))
            db.execute("""
                INSERT INTO mensajes (id, integrante, texto, fecha, respuesta) VALUES (?, ?, ?, ?, ?)
            """, (identificador, identidad, mensaje, int(self.ahora() * 1000), respuesta))
            db.execute("UPDATE integrantes SET escribe_hasta = 0 WHERE id = ?", (identidad,))
            return self.grupo(db)

    def buscar_respuesta(self, db, referencia):
        if referencia is None:
            return None
        if not isinstance(referencia, dict):
            raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "La referencia del mensaje no es válida.")
        identificador = texto(referencia, "id", 36, 36)
        autor = texto(referencia, "autorId", 36, 36)
        original = db.execute("""
            SELECT m.id, m.integrante AS autorId, i.nombre AS autor, m.texto
            FROM mensajes m JOIN integrantes i ON i.id = m.integrante
            WHERE m.id = ? AND m.integrante = ?
        """, (identificador, autor)).fetchone()
        if original is None:
            raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "El mensaje citado no aparece en el grupo.")
        return json.dumps(dict(original), ensure_ascii=False)

    def salir(self, autorizacion: str):
        with self.conexion() as db:
            db.execute("BEGIN IMMEDIATE")
            identidad = self.integrante(db, autorizacion)
            db.execute("""
                UPDATE integrantes SET token = NULL, foto = NULL, presente_hasta = 0, escribe_hasta = 0 WHERE id = ?
            """, (identidad,))

    def grupo(self, db) -> dict:
        ahora = self.ahora()
        miembro = db.execute("""
            SELECT i.id, i.nombre, i.cargo, COALESCE(d.rol, i.rol) AS rol, i.foto, i.presente_hasta > ? AS enLinea,
                   i.escribe_hasta > ? AS escribiendo FROM integrantes i
            LEFT JOIN integrantes_documentales d ON d.id = i.id
            WHERE i.token IS NOT NULL ORDER BY enLinea DESC, i.nombre COLLATE NOCASE
        """, (ahora, ahora))
        miembros = [dict(fila, enLinea=bool(fila["enLinea"]), escribiendo=bool(fila["escribiendo"])) for fila in miembro]
        mensajes = db.execute("""
            SELECT m.id, m.integrante AS autorId, i.nombre AS autor, COALESCE(d.rol, i.rol) AS rolAutor,
                   m.texto, m.fecha, m.respuesta
            FROM mensajes m JOIN integrantes i ON i.id = m.integrante
            LEFT JOIN integrantes_documentales d ON d.id = i.id
            ORDER BY m.orden DESC LIMIT 100
        """)
        return {
            "miembros": miembros,
            "mensajes": [dict(fila, respuesta=json.loads(fila["respuesta"]) if fila["respuesta"] else None) for fila in mensajes],
            "versionGrupo": 3,
        }
