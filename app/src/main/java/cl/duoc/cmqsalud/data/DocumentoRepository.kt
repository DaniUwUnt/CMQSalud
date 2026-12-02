package cl.duoc.cmqsalud.data

import android.content.Context
import androidx.room.withTransaction
import cl.duoc.cmqsalud.data.AlcanceDocumental.Acceso
import cl.duoc.cmqsalud.model.CambioDocumento
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.AdjuntoDocumento
import cl.duoc.cmqsalud.model.EventoAuditoriaDocumento
import cl.duoc.cmqsalud.model.MovimientoDocumental
import cl.duoc.cmqsalud.model.ReglasRevision
import cl.duoc.cmqsalud.model.SeguimientoDocumento
import cl.duoc.cmqsalud.model.contenido
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

data class DocumentoEnPapelera(
    val documento: Documento,
    val admiteBorradoDefinitivo: Boolean,
    val motivoRetiro: String? = null
)

class DocumentoRepository(
    private val database: CMQDatabase,
    private val auth: AuthRepository,
    private val context: Context
) : FuenteDocumental {
    private val dao = database.documentoDao()

    override fun observarTodos() = combine(dao.observarTodos(), auth.cambios) { documentos, _ ->
        val usuario = auth.sesionLocal() ?: return@combine emptyList()
        documentos.mapNotNull { visible(usuario, it) }
    }

    override fun observarPorId(id: Int) = combine(dao.observarPorId(id), auth.cambios) { documento, _ ->
        val usuario = auth.sesionLocal() ?: return@combine null
        documento?.takeIf { it.deletedAt == null }?.let { visible(usuario, it) }
    }

    override fun observarHistorial(id: Int) = combine(
        dao.observarHistorial(id), dao.observarPorId(id), auth.cambios
    ) { eventos, documento, _ ->
        val usuario = auth.sesionLocal()
        if (usuario != null && documento != null && documento.deletedAt == null &&
            acceso(usuario, documento) == Acceso.COMPLETO
        ) eventos.map { if (usuario.rol == RolDemo.RECURSOS_HUMANOS) it else it.copy(motivoRetiro = null) }
        else emptyList()
    }

    override fun observarCambios(id: Int) = combine(
        dao.observarCambiosDocumento(id), dao.observarPorId(id), auth.cambios
    ) { cambios, documento, _ ->
        val usuario = auth.sesionLocal()
        if (usuario != null && documento != null && documento.deletedAt == null &&
            acceso(usuario, documento) == Acceso.COMPLETO
        ) cambios else emptyList()
    }

    override fun observarSeguimiento() = combine(dao.observarTodos(), dao.observarCambios(), auth.cambios) { docs, cambios, _ ->
        val usuario = auth.sesionLocal() ?: return@combine emptyList()
        val documentos = docs.associateBy(Documento::id)
        cambios.mapNotNull { cambio ->
            val documento = documentos[cambio.documentoId] ?: return@mapNotNull null
            if (acceso(usuario, documento) == Acceso.COMPLETO &&
                (cambio.solicitanteId == usuario.id || AlcanceDocumental.puedeRevisar(usuario, documento, titular(documento)))
            ) SeguimientoDocumento(documento, cambio) else null
        }
    }

    override fun observarDocumentosPorRevisar() = combine(dao.observarTodos(), dao.observarCambios(), auth.cambios) { docs, cambios, _ ->
        val usuario = auth.sesionLocal() ?: return@combine emptyList()
        val conCorreccionPendiente = cambios.asSequence().filter { it.estado == ReglasRevision.PENDIENTE }
            .map { it.documentoId }.toSet()
        docs.filter { documento ->
            documento.estado == ReglasRevision.PENDIENTE &&
                documento.id !in conCorreccionPendiente &&
                AlcanceDocumental.puedeRevisar(usuario, documento, titular(documento))
        }
    }

    override fun observarDecisionesDocumento() = combine(dao.observarTodos(), dao.observarCambios(), auth.cambios) { docs, cambios, _ ->
        val usuario = auth.sesionLocal() ?: return@combine emptyList()
        // Al publicar una corrección, ambos registros reciben la misma fecha de revisión.
        val publicaciones = cambios.filter { it.estado == ReglasRevision.APROBADO && it.solicitanteId == usuario.id }
            .map { it.documentoId to it.fechaRevision }.toSet()
        docs.filter {
            (it.creadoPorId == usuario.id || it.titularId == usuario.id) &&
                it.fechaRevision != null && it.estado != ReglasRevision.PENDIENTE &&
                (it.id to it.fechaRevision) !in publicaciones && acceso(usuario, it) == Acceso.COMPLETO
        }
    }

    override fun observarPapelera() = combine(
        dao.observarEliminados(), dao.observarCambios(), dao.observarRetiros(), auth.cambios
    ) { documentos, cambios, retiros, _ ->
        val usuario = auth.sesionLocal()?.takeIf { it.rol == RolDemo.RECURSOS_HUMANOS } ?: return@combine emptyList()
        val conHistorialDeCambios = cambios.mapTo(mutableSetOf(), CambioDocumento::documentoId)
        val ultimoRetiro = retiros.distinctBy(EventoAuditoriaDocumento::documentoId)
            .associateBy(EventoAuditoriaDocumento::documentoId)
        documentos.mapNotNull { documento ->
            visible(usuario, documento)?.let {
                DocumentoEnPapelera(it, PapeleraRetencion.admiteBorradoDefinitivo(it, it.id in conHistorialDeCambios),
                    ultimoRetiro[it.id]?.motivoRetiro)
            }
        }
    }

    override fun observarMovimientos() = combine(
        dao.observarMovimientos((MovimientoDocumental.accionesDePapelera + MovimientoDocumental.accionesDeRevision).toList()),
        dao.observarTodos(), auth.cambios
    ) { eventos, documentos, _ ->
        val usuario = auth.sesionLocal() ?: return@combine emptyList()
        val activos = documentos.asSequence().filter { acceso(usuario, it) == Acceso.COMPLETO }
            .mapTo(mutableSetOf(), Documento::id)
        eventos.asSequence().mapNotNull { evento ->
            val tipo = evento.tipoDocumento ?: return@mapNotNull null
            if (!AlcanceDocumental.recibeMovimiento(
                usuario, evento.accion, tipo, evento.titularId, evento.creadoPorId, auth.buscarTitular(evento.titularId),
                evento.antecedenteSensible
            )) return@mapNotNull null
            MovimientoDocumental(evento.id, evento.documentoId, evento.documentoNombre, tipo,
                evento.accion, evento.fecha, evento.documentoId in activos)
        }.toList()
    }

    override fun observarAuditoriaGlobal() = combine(dao.observarAuditoriaGlobal(), auth.cambios) { eventos, _ ->
        if (auth.sesionLocal()?.rol != RolDemo.ADMINISTRADOR) return@combine emptyList()
        // La auditoría operativa del administrador omite nombres de documentos y observaciones.
        eventos.map { it.copy(documentoNombre = "Registro ${it.documentoId}", descripcion = "Evento documental registrado",
            motivoRetiro = null, tipoDocumento = null, titularId = null, creadoPorId = null) }
    }

    override fun titularesDeCarga(): List<UsuarioDemo> {
        val usuario = auth.sesionLocal() ?: return emptyList()
        return auth.titularesDisponibles().filter { AlcanceDocumental.puedeElegirTitular(usuario, it) }
    }

    override fun tiposDeCarga() = auth.sesionLocal()?.let(AlcanceDocumental::tiposDeCarga).orEmpty()
    override fun puedeSolicitar(documento: Documento) = auth.sesionLocal()?.let {
        AlcanceDocumental.puedeSolicitar(it, documento, titular(documento))
    } ?: false
    override fun puedeRevisar(documento: Documento) = auth.sesionLocal()?.let {
        AlcanceDocumental.puedeRevisar(it, documento, titular(documento))
    } ?: false
    override fun puedeRetirar(documento: Documento) = auth.sesionLocal()?.let {
        AlcanceDocumental.puedeRetirar(it, documento, titular(documento))
    } ?: false

    private fun actor() = auth.sesionLocal() ?: error("Inicia sesión para continuar.")
    private fun titular(documento: Documento) = auth.buscarTitular(documento.titularId)
    private fun acceso(usuario: UsuarioDemo, documento: Documento) =
        AlcanceDocumental.acceso(usuario, documento, titular(documento))

    private fun visible(usuario: UsuarioDemo, documento: Documento): Documento? = when (acceso(usuario, documento)) {
        Acceso.NINGUNO -> null
        Acceso.COMPLETO -> documento.copy(funcionario = titular(documento)?.nombre ?: documento.funcionario)
        Acceso.ESTADO -> documento.copy(
            nombre = "Licencia médica", descripcion = "", adjuntoUri = null, adjuntoNombre = null,
            adjuntos = emptyList(),
            observacionRevision = "", revisadoPor = null, fechaRevision = null, fechaLimite = null
        ).also { it.soloEstado = true }
    }

    private fun titularAutorizado(usuario: UsuarioDemo, id: String?): UsuarioDemo =
        auth.titularesDisponibles().firstOrNull { it.id == id && AlcanceDocumental.puedeElegirTitular(usuario, it) }
            ?: error("Selecciona un funcionario dentro de tu ámbito autorizado.")

    private fun validarContenido(documento: Documento) {
        require(documento.nombre.trim().length >= 3 && documento.descripcion.length <= 500) {
            "Revisa el nombre y la descripción."
        }
    }

    private suspend fun validarContrato(
        actor: UsuarioDemo, contratoId: Int?, titularId: String?, contratoAnterior: Int? = null
    ) {
        if (contratoId == null || contratoId == contratoAnterior) return
        val contrato = dao.buscarPorId(contratoId)
        check(contrato != null && contrato.tipo == cl.duoc.cmqsalud.model.GestionDocumento.CONTRATO &&
            contrato.deletedAt == null && contrato.titularId == titularId && acceso(actor, contrato) == Acceso.COMPLETO) {
            "Selecciona un contrato disponible del mismo funcionario."
        }
    }

    private suspend fun conservarAdjuntos(
        adjuntos: List<AdjuntoDocumento>, copias: MutableMap<String, String>, previos: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        adjuntos.distinctBy(AdjuntoDocumento::uri).map { archivo ->
            val uri = try {
                copias.getOrPut(archivo.uri) { AdjuntoUtils.conservar(context, archivo.uri, archivo.nombre) }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException || archivo.uri !in previos) throw error
                // Un adjunto previamente guardado conserva su referencia si el proveedor ya no responde.
                archivo.uri
            }
            archivo.copy(uri = uri)
        }
    }

    private suspend fun <T> guardarConArchivos(operacion: suspend (MutableMap<String, String>) -> T): T {
        val copias = mutableMapOf<String, String>()
        return try {
            database.withTransaction { operacion(copias) }
        } catch (error: Exception) {
            val creados = copias.filter { (origen, destino) -> origen != destino }.values
            if (creados.isNotEmpty()) withContext(NonCancellable) {
                runCatching {
                    database.withTransaction {
                        val referencias = dao.urisAdjuntasReferenciadas()
                        withContext(Dispatchers.IO) {
                            creados.filterNot { it in referencias }.forEach { AdjuntoUtils.borrarFotoInterna(context, it) }
                        }
                    }
                }
            }
            throw error
        }
    }

    override suspend fun guardar(documento: Documento, operacion: String?): Long = guardarConArchivos { copias ->
        val responsable = actor()
        require(!documento.antecedenteSensible || AlcanceDocumental.puedeMarcarAntecedente(responsable)) {
            "Tu cuenta requiere autorización para registrar antecedentes sensibles."
        }
        if (operacion != null) {
            dao.buscarRegistroRepetido(responsable.id, operacion)?.let { repetido ->
                check(repetido.antecedenteSensible == documento.antecedenteSensible) {
                    "La clasificación cambió. Confirma nuevamente el registro."
                }
                return@guardarConArchivos repetido.id.toLong()
            }
        }
        validarContenido(documento)
        require(documento.tipo in AlcanceDocumental.tiposDeCarga(responsable)) { "Tu perfil no puede cargar ese tipo documental." }
        val titular = titularAutorizado(responsable, documento.titularId)
        documento.gestion().validar(documento.tipo)
        validarContrato(responsable, documento.contratoId, titular.id)
        val adjuntos = conservarAdjuntos(documento.archivos(), copias)
        check(actor() == responsable) { "La sesión cambió." }
        val nuevo = documento.copy(
            id = 0, funcionario = titular.nombre, titularId = titular.id, creadoPorId = responsable.id,
            adjuntoUri = null, adjuntoNombre = null, adjuntos = adjuntos,
            estado = ReglasRevision.PENDIENTE, fechaModificacion = documento.fechaCarga,
            deletedAt = null, observacionRevision = "", revisadoPor = null, fechaRevision = null,
            operacionRegistro = operacion
        )
        val id = dao.insertar(nuevo).toInt()
        evento(nuevo.copy(id = id), responsable, "CREACIÓN", "Documento enviado a revisión")
        id.toLong()
    }

    override suspend fun actualizar(documento: Documento, reenvioDe: Long?): Boolean = guardarConArchivos { copias ->
        val responsable = actor()
        validarContenido(documento)
        val anterior = dao.buscarPorId(documento.id) ?: return@guardarConArchivos false
        if (anterior.deletedAt != null) return@guardarConArchivos false
        check(AlcanceDocumental.puedeSolicitar(responsable, anterior, titular(anterior))) { "Tu perfil no puede solicitar esta corrección." }
        require(anterior.antecedenteSensible == documento.antecedenteSensible) {
            "La corrección conserva la clasificación de acceso del documento."
        }
        check(anterior.fechaModificacion == documento.fechaModificacion) { "El documento cambió. Abre la versión vigente." }
        check(dao.cambioPendiente(anterior.id) == null) { "Ya existe una corrección en revisión." }
        val reenviada = reenvioDe?.let { id ->
            dao.buscarCambio(id)?.takeIf {
                it.documentoId == anterior.id && it.solicitanteId == responsable.id && it.estado == ReglasRevision.RECHAZADO
            } ?: error("La solicitud no se puede reenviar.")
        }
        val titularPropuesto = if (anterior.titularId == null) {
            check(responsable.rol == RolDemo.RECURSOS_HUMANOS)
            titularAutorizado(responsable, documento.titularId)
        } else titular(anterior) ?: error("No se encuentra el titular del documento.")
        documento.gestion().validar(anterior.tipo)
        validarContrato(responsable, documento.contratoId, titularPropuesto.id, anterior.contratoId)
        // El tipo oficial conserva su clasificación de acceso durante la corrección.
        val campos = buildList {
            if (anterior.nombre != documento.nombre) add("nombre")
            if (anterior.descripcion != documento.descripcion) add("descripción")
            if (anterior.archivos() != documento.archivos()) add("adjuntos")
            if (anterior.titularId != titularPropuesto.id) add("titular")
            if (anterior.fechaLimite != documento.fechaLimite) add("fecha límite")
            if (anterior.contratoId != documento.contratoId) add("contrato vinculado")
        }
        check(campos.isNotEmpty()) { "Ingresa un cambio para enviar a revisión." }
        val previos = anterior.archivos().mapTo(mutableSetOf(), AdjuntoDocumento::uri)
        val anteriorContenido = anterior.contenido().copy(
            adjuntos = conservarAdjuntos(anterior.archivos(), copias, previos)
        )
        val propuesta = documento.contenido().copy(
            adjuntos = conservarAdjuntos(documento.archivos(), copias, previos)
        )
        check(actor() == responsable) { "La sesión cambió." }
        val solicitud = dao.insertarCambio(CambioDocumento(
            documentoId = anterior.id, titularPropuestoId = titularPropuesto.id,
            titularPropuestoNombre = titularPropuesto.nombre, solicitanteId = responsable.id,
            solicitanteNombre = responsable.nombre, solicitanteCorreo = responsable.correo,
            fechaSolicitud = System.currentTimeMillis(), anterior = anteriorContenido, propuesta = propuesta,
            campos = campos.joinToString(), reenvioDe = reenviada?.id
        ))
        evento(anterior, responsable, if (reenviada == null) "SOLICITUD" else "REENVÍO",
            "Solicitud #$solicitud. Campos: ${campos.joinToString()}. La versión vigente se conserva.")
        true
    }

    override suspend fun revisar(id: Int, cambioId: Long?, nuevoEstado: String, observacion: String): Boolean =
        database.withTransaction {
            val responsable = actor()
            ReglasRevision.errorRevision(nuevoEstado, observacion)?.let { error(it) }
            val anterior = dao.buscarPorId(id) ?: return@withTransaction false
            if (anterior.deletedAt != null) return@withTransaction false
            check(AlcanceDocumental.puedeRevisar(responsable, anterior, titular(anterior))) { "Tu perfil no puede realizar esta revisión." }
            val cambio = dao.cambioPendiente(id)
            check(cambio?.id == cambioId) { "La solicitud cambió. Abre el detalle nuevamente." }
            if (cambio == null && anterior.estado != ReglasRevision.PENDIENTE) return@withTransaction false
            val fecha = System.currentTimeMillis()
            val motivo = observacion.trim()
            if (cambio != null) {
                check(dao.actualizarCambio(cambio.copy(
                    estado = nuevoEstado, revisorNombre = responsable.nombre, revisorCorreo = responsable.correo,
                    fechaRevision = fecha, motivo = motivo
                )) == 1)
            }
            val aplicar = cambio == null || nuevoEstado == ReglasRevision.APROBADO
            var vigente = anterior
            if (aplicar) {
                val contenido = cambio?.propuesta ?: anterior.contenido()
                validarContrato(responsable, contenido.contratoId, cambio?.titularPropuestoId ?: anterior.titularId,
                    anterior.contratoId)
                vigente = anterior.copy(
                    nombre = contenido.nombre, descripcion = contenido.descripcion, adjuntoUri = null,
                    adjuntoNombre = null, adjuntos = contenido.archivos(), estado = nuevoEstado,
                    titularId = cambio?.titularPropuestoId ?: anterior.titularId,
                    funcionario = cambio?.titularPropuestoNombre ?: anterior.funcionario,
                    observacionRevision = motivo, revisadoPor = responsable.nombre,
                    fechaRevision = fecha, fechaModificacion = fecha,
                    fechaLimite = contenido.fechaLimite, contratoId = contenido.contratoId
                )
                check(dao.actualizar(vigente) == 1)
            }
            val etiqueta = if (cambio == null) "Documento inicial" else "Solicitud #${cambio.id}"
            evento(vigente, responsable, "REVISIÓN",
                "$etiqueta: $nuevoEstado" + if (motivo.isBlank()) "" else ". $motivo", fecha = fecha)
            true
        }

    override suspend fun rectificarDecision(
        id: Int, estadoVisto: String, fechaModificacionVista: Long, observacion: String
    ): Boolean = database.withTransaction {
        val responsable = actor()
        val anterior = dao.buscarPorId(id) ?: return@withTransaction false
        if (anterior.deletedAt != null) return@withTransaction false
        check(AlcanceDocumental.puedeRevisar(responsable, anterior, titular(anterior))) {
            "Tu perfil no puede rectificar esta decisión."
        }
        check(anterior.estado == estadoVisto && anterior.fechaModificacion == fechaModificacionVista) {
            "El documento cambió. Vuelve a revisar la decisión vigente."
        }
        check(dao.cambioPendiente(id) == null) { "Resuelve la corrección pendiente antes de rectificar la decisión." }
        val nuevoEstado = ReglasRevision.estadoOpuesto(anterior.estado) ?: return@withTransaction false
        val motivo = observacion.trim()
        check(motivo.isNotBlank()) { "Indica el motivo de la rectificación." }
        ReglasRevision.errorRevision(nuevoEstado, motivo)?.let { error(it) }
        val fecha = maxOf(System.currentTimeMillis(), anterior.fechaModificacion + 1, (anterior.fechaRevision ?: 0L) + 1)
        check(dao.actualizar(anterior.copy(
            estado = nuevoEstado, observacionRevision = motivo, revisadoPor = responsable.nombre,
            fechaRevision = fecha, fechaModificacion = fecha
        )) == 1)
        evento(anterior, responsable, "RECTIFICACIÓN", "${anterior.estado} → $nuevoEstado. Motivo: $motivo", fecha = fecha)
        true
    }

    override suspend fun eliminar(documento: Documento, motivo: String) = database.withTransaction {
        val responsable = actor()
        val anterior = dao.buscarPorId(documento.id) ?: error("Documento no encontrado.")
        check(AlcanceDocumental.puedeRetirar(responsable, anterior, titular(anterior)) && anterior.deletedAt == null) {
            "Solo RR. HH. puede retirar documentos activos dentro de su ámbito."
        }
        val observacion = motivo.trim().takeIf(String::isNotBlank)
        require(observacion == null || observacion.length <= 500) { "El motivo admite hasta 500 caracteres." }
        val fecha = maxOf(System.currentTimeMillis(), anterior.fechaModificacion + 1)
        check(dao.actualizar(anterior.copy(deletedAt = fecha, fechaModificacion = fecha)) == 1)
        evento(anterior, responsable, "ELIMINACIÓN", "Movido a la papelera de recuperación",
            fecha = fecha, motivoRetiro = observacion)
    }

    override suspend fun restaurar(id: Int): Boolean = database.withTransaction {
        val responsable = actor()
        val anterior = dao.buscarPorId(id) ?: return@withTransaction false
        check(AlcanceDocumental.puedeRetirar(responsable, anterior, titular(anterior)))
        if (anterior.deletedAt == null) return@withTransaction false
        if (PapeleraRetencion.vencido(anterior.deletedAt) &&
            PapeleraRetencion.admiteBorradoDefinitivo(anterior, dao.contarCambios(id) > 0)
        ) return@withTransaction false
        val fecha = maxOf(System.currentTimeMillis(), anterior.fechaModificacion + 1)
        check(dao.actualizar(anterior.copy(deletedAt = null, fechaModificacion = fecha)) == 1)
        evento(anterior, responsable, "RESTAURACIÓN", "Documento recuperado desde la papelera", fecha = fecha)
        true
    }

    override suspend fun borrarDefinitivamente(id: Int): Boolean {
        val anterior = database.withTransaction {
            val responsable = actor()
            val documento = dao.buscarPorId(id) ?: return@withTransaction null
            check(AlcanceDocumental.puedeRetirar(responsable, documento, titular(documento)))
            if (dao.eliminarDefinitivamente(id) != 1) return@withTransaction null
            evento(documento, responsable, "PURGA MANUAL", "Eliminación definitiva desde papelera")
            documento
        } ?: return false
        if (anterior.archivos().isNotEmpty()) database.withTransaction {
            val referenciados = dao.urisAdjuntasReferenciadas() + BorradoresDocumento(context).urisAdjuntas()
            withContext(Dispatchers.IO) {
                anterior.archivos().filterNot { it.uri in referenciados }.forEach {
                    AdjuntoUtils.borrarFotoInterna(context, it.uri)
                }
            }
        }
        return true
    }

    private suspend fun evento(
        doc: Documento, actor: UsuarioDemo, accion: String, descripcion: String,
        fecha: Long = System.currentTimeMillis(), motivoRetiro: String? = null
    ) {
        dao.registrarEvento(EventoAuditoriaDocumento(
            documentoId = doc.id, documentoNombre = doc.nombre, actorCorreo = actor.correo,
            actorNombre = actor.nombre, accion = accion, descripcion = descripcion, fecha = fecha,
            motivoRetiro = motivoRetiro, tipoDocumento = doc.tipo, titularId = doc.titularId, creadoPorId = doc.creadoPorId,
            antecedenteSensible = doc.antecedenteSensible
        ))
    }
}
