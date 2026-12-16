"""Identidad del grupo a partir de las cuentas habilitadas por su administrador."""

import base64
from binascii import Error as ErrorBase64
from hashlib import pbkdf2_hmac
from hmac import compare_digest
from http import HTTPStatus
import secrets
import sqlite3
from uuid import UUID

from equipo import ErrorEquipo, ROLES, foto_perfil, huella, texto


VIGENCIA_SESION = 15 * 60
DOMINIOS_DE_PRUEBA = {"example.com", "example.net", "example.org"}


def correo_de_prueba(correo):
    usuario, _, dominio = correo.rpartition("@")
    return bool(usuario and "@" not in usuario and
                (dominio in DOMINIOS_DE_PRUEBA or dominio.endswith((".test", ".example", ".invalid"))))


def verificar_bytes(datos, campo, longitud):
    try:
        valor = base64.b64decode(datos[campo], validate=True)
        if len(valor) != longitud:
            raise ValueError()
        return valor
    except (ErrorBase64, KeyError, ValueError, TypeError):
        raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "El verificador de la cuenta no es válido.") from None


def leer_cuenta(datos):
    if not isinstance(datos, dict):
        raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Revisa el formato de las cuentas.")
    try:
        identidad = str(UUID(texto(datos, "id", 36, 36)))
    except ValueError:
        raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "La cuenta no tiene un identificador válido.") from None
    correo = texto(datos, "correo", 3, 254).lower()
    nombre = texto(datos, "nombre", 1, 160)
    cargo = texto(datos, "cargo", 0, 80)
    rol = texto(datos, "rol", 1, 32)
    unidad = texto(datos, "unidad", 0, 100)
    sensible, habilitada = datos.get("accesoSensible"), datos.get("habilitada")
    if ("@" not in correo or rol not in ROLES or not isinstance(habilitada, bool) or
            not isinstance(sensible, bool) or (rol in {"JEFATURA", "ADMINISTRATIVO"} and not unidad) or
            (sensible and rol not in {"ADMINISTRATIVO", "RECURSOS_HUMANOS"})):
        raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Revisa el correo, el rol y el ámbito de las cuentas.")
    return (identidad, correo, nombre, cargo, rol, unidad, sensible, habilitada,
            verificar_bytes(datos, "salt", 16), verificar_bytes(datos, "claveHash", 32))


class CuentasEquipo:
    def __init__(self, equipo, clave_administracion=None, acceso_directo=False, solo_cuentas_ficticias=False):
        self.equipo = equipo
        self.administracion = huella(clave_administracion) if clave_administracion else None
        self.acceso_directo = acceso_directo
        self.solo_cuentas_ficticias = solo_cuentas_ficticias
        with equipo.conexion() as db:
            db.executescript("""
                CREATE TABLE IF NOT EXISTS cuentas_equipo (
                    id TEXT PRIMARY KEY,
                    correo TEXT NOT NULL UNIQUE,
                    nombre TEXT NOT NULL,
                    cargo TEXT NOT NULL,
                    rol TEXT NOT NULL,
                    unidad TEXT NOT NULL,
                    sensible INTEGER NOT NULL,
                    habilitada INTEGER NOT NULL,
                    salt BLOB NOT NULL,
                    verificador BLOB NOT NULL,
                    intentos INTEGER NOT NULL DEFAULT 0,
                    reiniciar_intentos REAL NOT NULL DEFAULT 0
                );
                CREATE TABLE IF NOT EXISTS sesiones_equipo (
                    token TEXT PRIMARY KEY,
                    cuenta TEXT NOT NULL REFERENCES cuentas_equipo(id),
                    vence REAL NOT NULL
                );
                CREATE TABLE IF NOT EXISTS historial_ingresos (
                    id INTEGER PRIMARY KEY,
                    cuenta TEXT NOT NULL REFERENCES cuentas_equipo(id),
                    fecha INTEGER NOT NULL,
                    dispositivo TEXT NOT NULL
                );
                CREATE INDEX IF NOT EXISTS accesos_cuenta ON historial_ingresos(cuenta, id);
                CREATE TABLE IF NOT EXISTS usos_invitaciones (
                    codigo TEXT NOT NULL REFERENCES invitaciones(codigo),
                    cuenta TEXT NOT NULL REFERENCES cuentas_equipo(id),
                    PRIMARY KEY(codigo, cuenta)
                );
            """)

    def autorizar_administracion(self, autorizacion):
        tipo, _, clave = autorizacion.partition(" ")
        if self.administracion is None or tipo != "Bearer" or not compare_digest(huella(clave), self.administracion):
            raise ErrorEquipo(HTTPStatus.FORBIDDEN, "El código de administración no corresponde a esta sala.")

    def publicar(self, autorizacion, datos):
        self.autorizar_administracion(autorizacion)
        cuentas = datos.get("cuentas")
        if not isinstance(cuentas, list) or not 1 <= len(cuentas) <= 100:
            raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Selecciona entre 1 y 100 cuentas del piloto.")
        registros = [leer_cuenta(cuenta) for cuenta in cuentas]
        if self.solo_cuentas_ficticias and any(not correo_de_prueba(correo) for _, correo, *_ in registros):
            raise ErrorEquipo(HTTPStatus.UNPROCESSABLE_ENTITY,
                              "La sala pública admite correos de prueba, como usuario@cmq.test.")
        if any(len({r[campo] for r in registros}) != len(registros) for campo in (0, 1)):
            raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Hay cuentas o correos repetidos.")
        try:
            with self.equipo.conexion() as db:
                db.execute("BEGIN IMMEDIATE")
                for registro in registros:
                    self.actualizar_cuenta(db, registro)
        except sqlite3.IntegrityError:
            raise ErrorEquipo(HTTPStatus.CONFLICT, "Un correo ya pertenece a otra cuenta de esta sala.") from None
        return {"total": len(registros)}

    def actualizar_cuenta(self, db, registro):
        identidad, correo, nombre, cargo, rol, unidad, sensible, habilitada, salt, digest = registro
        previa = db.execute("SELECT * FROM cuentas_equipo WHERE id = ?", (identidad,)).fetchone()
        revocar = not habilitada or (previa is not None and
                                    (previa["correo"], previa["salt"], previa["verificador"]) != (correo, salt, digest))
        db.execute("""
            INSERT INTO cuentas_equipo(id, correo, nombre, cargo, rol, unidad, sensible, habilitada, salt, verificador)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET correo = excluded.correo, nombre = excluded.nombre, cargo = excluded.cargo,
                rol = excluded.rol, unidad = excluded.unidad, sensible = excluded.sensible,
                habilitada = excluded.habilitada, salt = excluded.salt, verificador = excluded.verificador
        """, registro)
        db.execute("UPDATE integrantes SET nombre = ?, cargo = ?, rol = ? WHERE id = ?", (nombre, cargo, rol, identidad))
        db.execute("UPDATE integrantes_documentales SET rol = ?, unidad = ?, sensible = ? WHERE id = ?",
                   (rol, unidad, sensible, identidad))
        if revocar:
            db.execute("DELETE FROM sesiones_equipo WHERE cuenta = ?", (identidad,))
            db.execute("UPDATE integrantes SET token = NULL, presente_hasta = 0, escribe_hasta = 0 WHERE id = ?", (identidad,))

    def iniciar_sesion(self, datos):
        correo = texto(datos, "correo", 3, 254).lower()
        clave = datos.get("clave")
        conectar = datos.get("conectar", False)
        if not isinstance(conectar, bool):
            raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Indica cómo quieres entrar a Equipo.")
        invitacion = None
        if conectar and not self.acceso_directo:
            if datos.get("invitacion") is None:
                raise ErrorEquipo(HTTPStatus.FORBIDDEN, "Esta sala requiere una invitación.")
            invitacion = huella(texto(datos, "invitacion", 1, 64))
        if not isinstance(clave, str) or not clave:
            raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Ingresa la contraseña de tu cuenta.")
        no_autorizada = ErrorEquipo(HTTPStatus.UNAUTHORIZED,
                                    "La sala no pudo confirmar tu cuenta. Revisa la contraseña o consulta al administrador.")
        if self.solo_cuentas_ficticias and not correo_de_prueba(correo):
            raise no_autorizada
        with self.equipo.conexion() as db:
            db.execute("BEGIN IMMEDIATE")
            cuenta = db.execute("SELECT * FROM cuentas_equipo WHERE correo = ? AND habilitada = 1", (correo,)).fetchone()
            if cuenta is None:
                raise no_autorizada
            ahora = self.equipo.ahora()
            vigente = cuenta["reiniciar_intentos"] > ahora
            intentos = cuenta["intentos"] if vigente else 0
            if intentos >= 8:
                raise ErrorEquipo(HTTPStatus.TOO_MANY_REQUESTS, "Espera un minuto antes de volver a intentar.")
            db.execute("UPDATE cuentas_equipo SET intentos = ?, reiniciar_intentos = ? WHERE id = ?",
                       (intentos + 1, cuenta["reiniciar_intentos"] if vigente else ahora + 60, cuenta["id"]))
        digest = pbkdf2_hmac("sha256", clave.encode("utf-8"), cuenta["salt"], 120_000)
        if not compare_digest(digest, cuenta["verificador"]):
            raise no_autorizada
        with self.equipo.conexion() as db:
            db.execute("BEGIN IMMEDIATE")
            valida = db.execute("""
                UPDATE cuentas_equipo SET intentos = 0 WHERE id = ? AND correo = ? AND habilitada = 1 AND verificador = ?
            """, (cuenta["id"], correo, digest))
            if valida.rowcount != 1:
                raise no_autorizada
            if conectar:
                actual = db.execute("SELECT * FROM cuentas_equipo WHERE id = ?", (cuenta["id"],)).fetchone()
                if invitacion is not None:
                    self.usar_invitacion(db, invitacion, actual["id"], permitir_reingreso=True)
                return {
                    "vinculo": self.vincular(db, actual, foto_perfil(datos), datos),
                    "cuenta": {campo: actual[campo] for campo in ("id", "nombre", "rol", "unidad", "cargo")},
                }
            token = secrets.token_urlsafe(32)
            db.execute("DELETE FROM sesiones_equipo WHERE vence <= ?", (self.equipo.ahora(),))
            db.execute("INSERT INTO sesiones_equipo(token, cuenta, vence) VALUES (?, ?, ?)",
                       (huella(token), cuenta["id"], self.equipo.ahora() + VIGENCIA_SESION))
        return {"token": token, "segundos": VIGENCIA_SESION}

    def unirse(self, autorizacion, datos):
        codigo = huella(texto(datos, "codigo", 1, 64))
        foto = foto_perfil(datos)
        with self.equipo.conexion() as db:
            db.execute("BEGIN IMMEDIATE")
            tipo, _, sesion = autorizacion.partition(" ")
            cuenta = None
            if tipo == "Bearer" and 1 <= len(sesion) <= 96:
                cuenta = db.execute("""
                    SELECT c.* FROM cuentas_equipo c JOIN sesiones_equipo s ON s.cuenta = c.id
                    WHERE s.token = ? AND s.vence > ? AND c.habilitada = 1
                """, (huella(sesion), self.equipo.ahora())).fetchone()
            if cuenta is None:
                raise ErrorEquipo(HTTPStatus.UNAUTHORIZED, "Confirma tu cuenta para volver a unirte al grupo.")
            self.usar_invitacion(db, codigo, cuenta["id"])
            return self.vincular(db, cuenta, foto, datos)

    def usar_invitacion(self, db, codigo, identidad, permitir_reingreso=False):
        invitacion = db.execute("SELECT usada, cupo, vence FROM invitaciones WHERE codigo = ?", (codigo,)).fetchone()
        usado = db.execute("SELECT 1 FROM usos_invitaciones WHERE codigo = ? AND cuenta = ?",
                           (codigo, identidad)).fetchone()
        if usado is not None and permitir_reingreso:
            return
        if invitacion is None:
            raise ErrorEquipo(HTTPStatus.FORBIDDEN, "La invitación no corresponde a esta sala.")
        if invitacion["vence"] <= self.equipo.ahora():
            raise ErrorEquipo(HTTPStatus.FORBIDDEN, "La invitación venció.")
        if usado is None:
            if invitacion["usada"] >= invitacion["cupo"]:
                raise ErrorEquipo(HTTPStatus.FORBIDDEN, "La invitación ya ocupó todos sus cupos.")
            db.execute("INSERT INTO usos_invitaciones(codigo, cuenta) VALUES (?, ?)", (codigo, identidad))
            db.execute("UPDATE invitaciones SET usada = usada + 1 WHERE codigo = ?", (codigo,))

    def historial(self, autorizacion):
        with self.equipo.conexion() as db:
            identidad = self.equipo.integrante(db, autorizacion)
            accesos = db.execute("""
                SELECT fecha, dispositivo FROM historial_ingresos WHERE cuenta = ? ORDER BY id DESC LIMIT 20
            """, (identidad,))
            return [dict(fila) for fila in accesos]

    def vincular(self, db, cuenta, foto, datos):
        identidad = cuenta["id"]
        dispositivo = datos.get("dispositivo")
        modelo = " ".join(dispositivo.split())[:80] if isinstance(dispositivo, str) else ""
        db.execute("INSERT INTO historial_ingresos(cuenta, fecha, dispositivo) VALUES (?, ?, ?)",
                   (identidad, int(self.equipo.ahora() * 1000), modelo or "Dispositivo sin identificar"))
        db.execute("""
            DELETE FROM historial_ingresos WHERE cuenta = ? AND id NOT IN
                (SELECT id FROM historial_ingresos WHERE cuenta = ? ORDER BY id DESC LIMIT 20)
        """, (identidad, identidad))
        token = secrets.token_urlsafe(32)
        db.execute("""
            INSERT INTO integrantes(id, token, nombre, cargo, rol, foto) VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET token = excluded.token, nombre = excluded.nombre,
                cargo = excluded.cargo, rol = excluded.rol, foto = COALESCE(excluded.foto, integrantes.foto),
                presente_hasta = 0, escribe_hasta = 0
        """, (identidad, huella(token), cuenta["nombre"], cuenta["cargo"], cuenta["rol"], foto))
        db.execute("""
            INSERT INTO integrantes_documentales(id, rol, unidad, sensible) VALUES (?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET rol = excluded.rol, unidad = excluded.unidad, sensible = excluded.sensible
        """, (identidad, cuenta["rol"], cuenta["unidad"], cuenta["sensible"]))
        return {"id": identidad, "token": token}
