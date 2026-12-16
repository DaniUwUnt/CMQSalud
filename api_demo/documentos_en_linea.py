"""Registro documental del piloto. Los permisos y las transiciones se validan en el servidor."""
from base64 import b64decode
from binascii import Error as ErrorBase64
from datetime import date
from hashlib import sha256
from http import HTTPStatus
import json
from threading import Condition
import time
from uuid import UUID

from documentos import MAX_ADJUNTOS, MAX_BYTES, mime_archivo
from equipo import ErrorEquipo, texto


PERMISO = "Permiso"
LICENCIA = "Licencia médica"
SENSIBLES = {LICENCIA, "Antecedente personal sensible"}
TIPOS = {"Contrato", "Anexo laboral", "Certificado", PERMISO} | SENSIBLES
PENDIENTE = "Pendiente"
APROBADO = "Aprobado"
RECHAZADO = "Rechazado"
RETENCION_MS = 20 * 24 * 60 * 60 * 1000
MOVIMIENTOS_PAPELERA = {"ELIMINACIÓN", "RESTAURACIÓN", "PURGA MANUAL", "PURGA AUTOMÁTICA"}
MOVIMIENTOS_REVISION = {"REVISIÓN", "RECTIFICACIÓN"}
EPOCA = date(1970, 1, 1)
DIAS_FECHA = range((date(1900, 1, 1) - EPOCA).days, (date(2100, 12, 31) - EPOCA).days + 1)


def entero(valor, etiqueta):
    if type(valor) is not int or not 0 < valor < 2**63:
        raise ErrorEquipo(HTTPStatus.BAD_REQUEST, f"Revisa {etiqueta}.")
    return valor


def asegurar(condicion, mensaje, estado=HTTPStatus.CONFLICT):
    if not condicion:
        raise ErrorEquipo(estado, mensaje)


def misma_unidad(persona, titular):
    return bool(persona["unidad"]) and persona["unidad"].casefold() == titular["unidad"].casefold()


def acceso(persona, documento, titular):
    rol, tipo = persona["rol"], documento["tipo"]
    sensible = tipo in SENSIBLES or documento.get("antecedenteSensible") is True
    if rol == "FUNCIONARIO":
        return "completo" if persona["id"] == documento["titularId"] else None
    if rol == "JEFATURA":
        if not misma_unidad(persona, titular):
            return None
        if tipo == LICENCIA:
            return "estado"
        return None if sensible else "completo"
    autorizado = not sensible or persona["sensible"]
    if autorizado and (rol == "RECURSOS_HUMANOS" or (rol == "ADMINISTRATIVO" and misma_unidad(persona, titular))):
        return "completo"
    return None


def permite_cargar(persona, tipo, antecedente_sensible=False):
    rol = persona["rol"]
    if rol == "FUNCIONARIO":
        return tipo == PERMISO and not antecedente_sensible
    sensible = tipo in SENSIBLES or antecedente_sensible
    return rol in {"ADMINISTRATIVO", "RECURSOS_HUMANOS"} and (
        tipo in TIPOS and (not sensible or persona["sensible"])
    )


def recibe_movimiento(actor, accion, documento, titular):
    if acceso(actor, documento, titular) != "completo":
        return False
    rol = actor["rol"]
    papelera = accion in MOVIMIENTOS_PAPELERA
    revision = accion in MOVIMIENTOS_REVISION
    if rol == "RECURSOS_HUMANOS":
        return papelera or revision
    if rol == "JEFATURA":
        return documento["tipo"] == PERMISO and (papelera or revision)
    return rol in {"FUNCIONARIO", "ADMINISTRATIVO"} and papelera and (
        actor["id"] in {documento["titularId"], documento["creadoPorId"]}
    )


def puede_elegir(persona, titular):
    if titular["rol"] == "ADMINISTRADOR":
        return False
    rol = persona["rol"]
    return (rol == "RECURSOS_HUMANOS" or
            (rol == "ADMINISTRATIVO" and misma_unidad(persona, titular)) or
            (rol == "FUNCIONARIO" and persona["id"] == titular["id"]))


class DocumentosEnLinea:
    def __init__(self, equipo):
        self.equipo = equipo
        self.cambio = Condition()
        with equipo.conexion() as db:
            db.executescript("""
                CREATE TABLE IF NOT EXISTS documentos_en_linea (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    titular TEXT NOT NULL REFERENCES integrantes_documentales (id),
                    autor TEXT NOT NULL REFERENCES integrantes_documentales (id),
                    operacion TEXT NOT NULL,
                    tipo TEXT NOT NULL,
                    datos TEXT NOT NULL,
                    UNIQUE (autor, operacion)
                );
                CREATE TABLE IF NOT EXISTS adjuntos_en_linea (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    documento INTEGER NOT NULL REFERENCES documentos_en_linea (id) ON DELETE CASCADE,
                    nombre TEXT NOT NULL,
                    mime TEXT NOT NULL,
                    datos BLOB NOT NULL
                );
                CREATE TABLE IF NOT EXISTS correcciones_en_linea (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    documento INTEGER NOT NULL REFERENCES documentos_en_linea (id) ON DELETE CASCADE,
                    datos TEXT NOT NULL
                );
                CREATE INDEX IF NOT EXISTS idx_correcciones_en_linea ON correcciones_en_linea(documento);
                CREATE TABLE IF NOT EXISTS auditoria_en_linea (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    documento INTEGER NOT NULL,
                    titulo TEXT NOT NULL,
                    autor TEXT NOT NULL,
                    accion TEXT NOT NULL,
                    descripcion TEXT NOT NULL,
                    fecha INTEGER NOT NULL,
                    contexto TEXT,
                    motivo_retiro TEXT
                );
                CREATE INDEX IF NOT EXISTS idx_auditoria_en_linea ON auditoria_en_linea(documento);
            """)
            db.execute("BEGIN IMMEDIATE")
            columnas = {fila["name"] for fila in db.execute("PRAGMA table_info(auditoria_en_linea)")}
            if "contexto" not in columnas:
                db.execute("ALTER TABLE auditoria_en_linea ADD COLUMN contexto TEXT")
            if "motivo_retiro" not in columnas:
                db.execute("ALTER TABLE auditoria_en_linea ADD COLUMN motivo_retiro TEXT")

    def publicar_cambio(self):
        with self.cambio:
            self.cambio.notify_all()

    def ahora_ms(self):
        return int(self.equipo.ahora() * 1000)

    def persona(self, db, identidad, activa=False):
        consulta = """
            SELECT d.id, d.rol, d.unidad, d.sensible, i.nombre
            FROM integrantes_documentales d JOIN integrantes i ON i.id = d.id WHERE d.id = ?
        """
        if activa:
            consulta += " AND i.token IS NOT NULL"
        return db.execute(consulta, (identidad,)).fetchone()

    def actor(self, db, auth):
        persona = self.persona(db, self.equipo.integrante(db, auth), activa=True)
        asegurar(persona is not None, "La cuenta no tiene acceso documental en la sala. Consulta al administrador.",
                 HTTPStatus.FORBIDDEN)
        return persona

    def autorizar_carga_http(self, auth):
        with self.equipo.conexion() as db:
            self.actor(db, auth)

    def cargar(self, auth, datos, *, antecedente_sensible=False):
        try:
            operacion = str(UUID(texto(datos, "operacion", 36, 36)))
        except ValueError:
            raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "El identificador de carga no es válido.") from None
        with self.equipo.conexion() as db:
            db.execute("BEGIN IMMEDIATE")
            actor = self.actor(db, auth)
            tipo = texto(datos, "tipo", 1, 80)
            asegurar(permite_cargar(actor, tipo, antecedente_sensible),
                     "Tu rol no puede registrar ese tipo de documento con la clasificación solicitada.",
                     HTTPStatus.FORBIDDEN)
            repetida = db.execute("SELECT id, datos FROM documentos_en_linea WHERE autor = ? AND operacion = ?",
                                  (actor["id"], operacion)).fetchone()
            if repetida:
                marcado = json.loads(repetida["datos"]).get("antecedenteSensible") is True
                asegurar(marcado == antecedente_sensible, "La clasificación cambió. Confirma nuevamente el registro.")
                return {"id": repetida["id"]}
            titular = self.persona(db, texto(datos, "titularId", 36, 36), activa=True)
            asegurar(titular and puede_elegir(actor, titular), "Selecciona un titular dentro de tu ámbito.",
                     HTTPStatus.FORBIDDEN)
            fecha = self.ahora_ms()
            cursor = db.execute("INSERT INTO documentos_en_linea(titular, autor, operacion, tipo, datos) VALUES (?, ?, ?, ?, '{}')",
                                (titular["id"], actor["id"], operacion, tipo))
            doc_id = cursor.lastrowid
            contenido = self.contenido(db, doc_id, datos, permite_previos=False)
            contenido.update(self.gestion(db, actor, titular["id"], tipo, datos))
            documento = dict(contenido, id=doc_id, tipo=tipo, titularId=titular["id"], funcionario=titular["nombre"],
                             creadoPorId=actor["id"], estado=PENDIENTE, fechaCarga=fecha, fechaModificacion=fecha,
                             deletedAt=None, observacionRevision="", revisadoPor=None, fechaRevision=None,
                             antecedenteSensible=antecedente_sensible)
            self.guardar(db, documento)
            self.evento(db, documento, actor, "CREACIÓN", "Documento enviado a revisión", fecha)
        self.publicar_cambio()
        return {"id": doc_id}

    def contenido(self, db, doc_id, datos, permite_previos):
        nombre = texto(datos, "nombre", 3, 200)
        descripcion = texto(datos, "descripcion", 0, 500)
        archivos = datos.get("adjuntos")
        asegurar(isinstance(archivos, list) and len(archivos) <= MAX_ADJUNTOS,
                 "Puedes guardar hasta 8 adjuntos por versión.", HTTPStatus.BAD_REQUEST)
        total = 0
        adjuntos = []
        for a in archivos:
            asegurar(isinstance(a, dict), "Revisa el formato del adjunto.", HTTPStatus.BAD_REQUEST)
            id_archivo = a.get("archivo")
            if id_archivo is not None:
                fila = db.execute("""
                    SELECT nombre, length(datos) AS tamano FROM adjuntos_en_linea WHERE documento = ? AND id = ?
                """, (doc_id, entero(id_archivo, "el adjunto"))).fetchone() if permite_previos else None
                asegurar(fila is not None, "El adjunto indicado no pertenece a este documento.", HTTPStatus.BAD_REQUEST)
                nombre_archivo, cantidad = fila["nombre"], fila["tamano"]
            else:
                nombre_archivo = texto(a, "nombre", 1, 180)
                try:
                    contenido = b64decode(a["datos"], validate=True)
                except (ErrorBase64, KeyError, TypeError, ValueError):
                    raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "El adjunto tiene un formato inválido.") from None
                cantidad = len(contenido)
                mime = mime_archivo(contenido)
                cursor = db.execute("INSERT INTO adjuntos_en_linea(documento,nombre,mime,datos) VALUES(?,?,?,?)",
                                    (doc_id, nombre_archivo, mime, contenido))
                id_archivo = cursor.lastrowid
            total += cantidad
            asegurar(total <= MAX_BYTES, "Los adjuntos superan 8 MB en total.", HTTPStatus.REQUEST_ENTITY_TOO_LARGE)
            adjuntos.append({"nombre": nombre_archivo, "bytes": cantidad, "uri": f"cmq-doc://{doc_id}/{id_archivo}"})
        return {"nombre": nombre, "descripcion": descripcion, "adjuntos": adjuntos}

    def gestion(self, db, actor, titular_id, tipo, datos, vigente=None):
        anterior = {k: (vigente or {}).get(k) for k in ("fechaLimite", "contratoId")}
        if "gestion" not in datos:
            return anterior
        valores = datos["gestion"]
        asegurar(isinstance(valores, dict), "Revisa los datos del plazo y contrato.", HTTPStatus.BAD_REQUEST)
        plazo = valores.get("fechaLimite")
        contrato_id = valores.get("contratoId")
        asegurar(plazo is None or (tipo in TIPOS and type(plazo) is int and plazo in DIAS_FECHA),
                 "Revisa la fecha del documento.", HTTPStatus.BAD_REQUEST)
        asegurar(contrato_id is None or (tipo == "Anexo laboral" and type(contrato_id) is int and 0 < contrato_id < 2**31),
                 "Selecciona un contrato válido para el anexo laboral.",
                 HTTPStatus.BAD_REQUEST)
        if contrato_id is not None and contrato_id != anterior["contratoId"]:
            self.validar_contrato(db, actor, titular_id, contrato_id)
        return {"fechaLimite": plazo, "contratoId": contrato_id}

    def validar_contrato(self, db, actor, titular_id, contrato_id):
        identidad = entero(contrato_id, "el contrato vinculado")
        fila = db.execute("SELECT datos FROM documentos_en_linea WHERE id = ?", (identidad,)).fetchone()
        contrato = json.loads(fila["datos"]) if fila else None
        asegurar(contrato and contrato["tipo"] == "Contrato" and contrato["deletedAt"] is None and
                 contrato["titularId"] == titular_id and
                 acceso(actor, contrato, self.persona(db, titular_id)) == "completo",
                 "Selecciona un contrato disponible del mismo funcionario.", HTTPStatus.BAD_REQUEST)

    @staticmethod
    def leer(db, doc_id):
        fila = db.execute("SELECT datos FROM documentos_en_linea WHERE id = ?", (doc_id,)).fetchone()
        asegurar(fila is not None, "El documento ya no está disponible.", HTTPStatus.NOT_FOUND)
        return json.loads(fila["datos"])

    @staticmethod
    def guardar(db, documento):
        db.execute("UPDATE documentos_en_linea SET datos = ? WHERE id = ?", (json.dumps(documento), documento["id"]))

    @staticmethod
    def correcciones(db, doc_id):
        return [dict(json.loads(fila["datos"]), id=fila["id"]) for fila in db.execute(
            "SELECT id, datos FROM correcciones_en_linea WHERE documento = ? ORDER BY id DESC", (doc_id,))]

    def evento(self, db, doc, actor, accion, descripcion, fecha, motivo_retiro=None):
        contexto = json.dumps({campo: doc.get(campo) for campo in ("tipo", "titularId", "creadoPorId", "antecedenteSensible")})
        db.execute("""
            INSERT INTO auditoria_en_linea(documento,titulo,autor,accion,descripcion,fecha,contexto,motivo_retiro)
            VALUES(?,?,?,?,?,?,?,?)
        """, (doc["id"], doc["nombre"], actor["nombre"], accion, descripcion, fecha, contexto, motivo_retiro))

    def actuar(self, auth, doc_id, peticion):
        accion = texto(peticion, "accion", 2, 30)
        esperada = entero(peticion.get("revision"), "la versión del documento")
        with self.equipo.conexion() as db:
            db.execute("BEGIN IMMEDIATE")
            actor = self.actor(db, auth)
            doc = self.leer(db, doc_id)
            titular = self.persona(db, doc["titularId"])
            asegurar(acceso(actor, doc, titular) == "completo", "Tu rol no puede acceder a este documento.",
                     HTTPStatus.FORBIDDEN)
            asegurar(esperada == doc["fechaModificacion"], "El documento cambió. Revisa la versión actual.")
            cambios = self.correcciones(db, doc_id)
            pendiente = next((c for c in cambios if c["estado"] == PENDIENTE), None)
            fecha = max(self.ahora_ms(), doc["fechaModificacion"] + 1)
            if accion in {"retirar", "restaurar", "borrar"}:
                asegurar(actor["rol"] == "RECURSOS_HUMANOS", "La papelera requiere permiso de RR. HH.",
                         HTTPStatus.FORBIDDEN)
                guardar = self.gestionar_papelera(db, actor, doc, accion, cambios, fecha, peticion)
            else:
                asegurar(doc["deletedAt"] is None, "El documento está en la papelera.")
                guardar = True
                if accion == "corregir":
                    asegurar(actor["rol"] in {"FUNCIONARIO", "ADMINISTRATIVO", "RECURSOS_HUMANOS"},
                             "Tu rol no puede solicitar correcciones.", HTTPStatus.FORBIDDEN)
                    self.corregir(db, doc, actor, peticion, cambios, pendiente, fecha)
                elif accion in {"revisar", "rectificar"}:
                    asegurar(self.rol_revisor(actor, doc), "Tu rol no puede resolver esta revisión.",
                             HTTPStatus.FORBIDDEN)
                    self.revisar(db, doc, actor, peticion, pendiente, fecha, accion == "rectificar")
                else:
                    raise ErrorEquipo(HTTPStatus.BAD_REQUEST, "Acción documental desconocida.")
            if guardar:
                doc["fechaModificacion"] = fecha
                self.guardar(db, doc)
        self.publicar_cambio()

    @staticmethod
    def rol_revisor(actor, doc):
        return actor["rol"] == "RECURSOS_HUMANOS" or (actor["rol"] == "JEFATURA" and doc["tipo"] == PERMISO)

    def corregir(self, db, doc, actor, datos, cambios, pendiente, fecha):
        asegurar(pendiente is None, "Ya existe una corrección en revisión.")
        reenvio = datos.get("reenvio")
        if reenvio is not None:
            asegurar(any(c["id"] == reenvio and c["solicitanteId"] == actor["id"] and c["estado"] == RECHAZADO
                          for c in cambios), "La solicitud no se puede reenviar.")
        anteriores = (("nombre", "nombre"), ("descripcion", "descripción"), ("adjuntos", "adjuntos"),
                      ("fechaLimite", "fecha límite"), ("contratoId", "contrato vinculado"))
        anterior = {k: doc.get(k) for k, _ in anteriores}
        propuesta = self.contenido(db, doc["id"], datos, permite_previos=True)
        propuesta.update(self.gestion(db, actor, doc["titularId"], doc["tipo"], datos, doc))
        campos = [campo for clave, campo in anteriores if propuesta[clave] != anterior[clave]]
        asegurar(campos, "Ingresa un cambio para enviar a revisión.", HTTPStatus.BAD_REQUEST)
        cambio = dict(documentoId=doc["id"], titularPropuestoId=doc["titularId"], titularPropuestoNombre=doc["funcionario"],
                      solicitanteId=actor["id"], solicitanteNombre=actor["nombre"], solicitanteCorreo="",
                      fechaSolicitud=fecha, anterior=anterior, propuesta=propuesta, campos=", ".join(campos),
                      estado=PENDIENTE, motivo="", reenvioDe=reenvio)
        cur = db.execute("INSERT INTO correcciones_en_linea(documento,datos) VALUES(?,?)", (doc["id"], json.dumps(cambio)))
        self.evento(db, doc, actor, "REENVÍO" if reenvio else "SOLICITUD", f"Solicitud #{cur.lastrowid}: {cambio['campos']}", fecha)

    def revisar(self, db, doc, actor, datos, pendiente, fecha, rectificar):
        motivo = texto(datos, "motivo", 0, 500)
        if rectificar:
            asegurar(pendiente is None, "Resuelve primero la corrección pendiente.")
            asegurar(doc["estado"] in {APROBADO, RECHAZADO} and bool(motivo),
                     "Indica el motivo de la rectificación.", HTTPStatus.BAD_REQUEST)
            nuevo = RECHAZADO if doc["estado"] == APROBADO else APROBADO
        else:
            nuevo = texto(datos, "estado", 1, 20)
            asegurar(nuevo in {APROBADO, RECHAZADO} and (nuevo != RECHAZADO or motivo),
                     "Selecciona una decisión válida e indica el motivo del rechazo.", HTTPStatus.BAD_REQUEST)
            asegurar(datos.get("cambioId") == (pendiente["id"] if pendiente else None), "La solicitud cambió.")
            asegurar(pendiente is not None or doc["estado"] == PENDIENTE, "La revisión ya se resolvió.")
        if pendiente is not None:
            pendiente.update(estado=nuevo, revisorNombre=actor["nombre"], revisorCorreo="", fechaRevision=fecha, motivo=motivo)
            db.execute("UPDATE correcciones_en_linea SET datos = ? WHERE id = ?", (json.dumps(pendiente), pendiente["id"]))
            if nuevo == APROBADO:
                contrato = pendiente["propuesta"].get("contratoId")
                if contrato is not None and contrato != doc.get("contratoId"):
                    self.validar_contrato(db, actor, doc["titularId"], contrato)
                doc.update(pendiente["propuesta"])
        if pendiente is None or nuevo == APROBADO:
            doc.update(estado=nuevo, revisadoPor=actor["nombre"], observacionRevision=motivo, fechaRevision=fecha)
        self.evento(db, doc, actor, "RECTIFICACIÓN" if rectificar else "REVISIÓN",
                    f"{nuevo}. {motivo}".strip(), fecha)

    def gestionar_papelera(self, db, actor, doc, accion, cambios, fecha, peticion):
        if accion == "retirar":
            asegurar(doc["deletedAt"] is None, "El documento ya está en la papelera.")
            motivo = texto(peticion, "motivo", 0, 500) if peticion.get("motivo") is not None else None
            doc["deletedAt"] = fecha
            self.evento(db, doc, actor, "ELIMINACIÓN", "Movido a la papelera de recuperación", fecha, motivo or None)
            return True
        asegurar(doc["deletedAt"] is not None, "El documento no está en la papelera.")
        borrable = doc["estado"] == PENDIENTE and not cambios
        if accion == "restaurar":
            asegurar(not borrable or fecha < doc["deletedAt"] + RETENCION_MS, "Venció el plazo de restauración.")
            doc["deletedAt"] = None
            self.evento(db, doc, actor, "RESTAURACIÓN", "Documento recuperado desde la papelera", fecha)
            return True
        asegurar(borrable, "El historial de este documento requiere conservarlo en la papelera.")
        self.evento(db, doc, actor, "PURGA MANUAL", "Eliminación definitiva desde papelera", fecha)
        db.execute("DELETE FROM documentos_en_linea WHERE id = ?", (doc["id"],))
        return False

    def purgar_vencidos(self):
        corte = self.ahora_ms() - RETENCION_MS
        consulta = """
            SELECT e.datos FROM documentos_en_linea e
            WHERE json_extract(e.datos, '$.deletedAt') <= ? AND json_extract(e.datos, '$.estado') = ?
            AND NOT EXISTS(SELECT 1 FROM correcciones_en_linea c WHERE c.documento = e.id)
        """
        with self.equipo.conexion() as db:
            if not db.execute(consulta + " LIMIT 1", (corte, PENDIENTE)).fetchone():
                return
            db.execute("BEGIN IMMEDIATE")
            for fila in db.execute(consulta, (corte, PENDIENTE)).fetchall():
                doc = json.loads(fila["datos"])
                self.evento(db, doc, {"nombre": "Sistema"}, "PURGA AUTOMÁTICA", "Retención de 20 días cumplida", self.ahora_ms())
                db.execute("DELETE FROM documentos_en_linea WHERE id = ?", (doc["id"],))
        self.publicar_cambio()

    def consultar(self, auth, version="", espera=12.0):
        limite = time.monotonic() + espera
        self.autorizar_carga_http(auth)
        self.purgar_vencidos()
        with self.cambio:
            while True:
                with self.equipo.conexion() as db:
                    db.execute("BEGIN")
                    actor = self.actor(db, auth)
                    datos = self.instantanea(db, actor)
                    actual = sha256(json.dumps(datos, sort_keys=True).encode()).hexdigest()[:32]
                    if version != actual:
                        return dict(datos, version=actual)
                quedan = limite - time.monotonic()
                if quedan <= 0:
                    return None
                self.cambio.wait(quedan)

    @staticmethod
    def cuenta_visible(persona):
        return {"id": persona["id"], "nombre": persona["nombre"], "rol": persona["rol"],
                "unidad": persona["unidad"], "accesoSensible": bool(persona["sensible"]), "correo": "", "cargo": ""}

    def instantanea(self, db, actor):
        titulares = db.execute("""
            SELECT d.id, d.rol, d.unidad, d.sensible, i.nombre
            FROM integrantes_documentales d JOIN integrantes i ON i.id = d.id
            WHERE i.token IS NOT NULL ORDER BY i.nombre COLLATE NOCASE
        """)
        resultado = dict(cuenta=self.cuenta_visible(actor),
                         titulares=[self.cuenta_visible(t) for t in titulares if puede_elegir(actor, t)],
                         documentos=[], historial=[], cambios=[], movimientos=[])
        completos = set()
        activos = set()
        for fila in db.execute("SELECT datos FROM documentos_en_linea ORDER BY id DESC"):
            doc = json.loads(fila["datos"])
            alcance = acceso(actor, doc, self.persona(db, doc["titularId"]))
            if alcance is None or (doc["deletedAt"] is not None and actor["rol"] != "RECURSOS_HUMANOS"):
                continue
            cambios = []
            if alcance == "estado":
                doc = dict(doc, nombre=LICENCIA, descripcion="", adjuntos=[], observacionRevision="",
                           revisadoPor=None, fechaRevision=None, fechaLimite=None, soloEstado=True)
            elif doc["deletedAt"] is None:
                completos.add(doc["id"])
                activos.add(doc["id"])
                cambios = self.correcciones(db, doc["id"])
                resultado["cambios"].extend(cambios)
            else:
                completos.add(doc["id"])
                cambios = self.correcciones(db, doc["id"])
            completo = alcance == "completo"
            resultado["documentos"].append(dict(
                documento=doc, revisar=completo and self.rol_revisor(actor, doc),
                corregir=completo and actor["rol"] in {"FUNCIONARIO", "ADMINISTRATIVO", "RECURSOS_HUMANOS"},
                retirar=completo and actor["rol"] == "RECURSOS_HUMANOS",
                borrar=doc["deletedAt"] is not None and doc["estado"] == PENDIENTE and not cambios
            ))
        admin = actor["rol"] == "ADMINISTRADOR"
        rrhh = actor["rol"] == "RECURSOS_HUMANOS"
        titulares_cache = {}
        for fila in db.execute("SELECT * FROM auditoria_en_linea ORDER BY id DESC"):
            if admin or fila["documento"] in completos:
                resultado["historial"].append(dict(
                    id=fila["id"], documentoId=fila["documento"],
                    documentoNombre=f"Registro {fila['documento']}" if admin else fila["titulo"],
                    actorNombre=fila["autor"], actorCorreo="", accion=fila["accion"], fecha=fila["fecha"],
                    descripcion="Evento documental registrado" if admin else fila["descripcion"],
                    motivoRetiro=fila["motivo_retiro"] if rrhh else None
                ))
            if (admin or not fila["contexto"] or
                    fila["accion"] not in MOVIMIENTOS_PAPELERA | MOVIMIENTOS_REVISION):
                continue
            documento = json.loads(fila["contexto"])
            titular_id = documento["titularId"]
            if titular_id not in titulares_cache:
                titulares_cache[titular_id] = self.persona(db, titular_id)
            if recibe_movimiento(actor, fila["accion"], documento, titulares_cache[titular_id]):
                resultado["movimientos"].append(dict(
                    id=fila["id"], documentoId=fila["documento"], nombre=fila["titulo"], tipo=documento["tipo"],
                    accion=fila["accion"], fecha=fila["fecha"], disponible=fila["documento"] in activos
                ))
        return resultado

    def descargar(self, auth, doc_id, archivo_id):
        with self.equipo.conexion() as db:
            db.execute("BEGIN")
            actor = self.actor(db, auth)
            doc = self.leer(db, doc_id)
            asegurar(acceso(actor, doc, self.persona(db, doc["titularId"])) == "completo" and
                     (doc["deletedAt"] is None or actor["rol"] == "RECURSOS_HUMANOS"),
                     "Tu rol no tiene acceso al adjunto.", HTTPStatus.FORBIDDEN)
            fila = db.execute("SELECT datos, mime FROM adjuntos_en_linea WHERE documento = ? AND id = ?",
                              (doc_id, archivo_id)).fetchone()
            asegurar(fila is not None, "El adjunto ya no está disponible.", HTTPStatus.NOT_FOUND)
            return fila["datos"], fila["mime"]
