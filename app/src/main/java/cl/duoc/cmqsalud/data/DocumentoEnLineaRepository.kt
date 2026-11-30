package cl.duoc.cmqsalud.data

import android.content.Context
import android.net.Uri
import cl.duoc.cmqsalud.data.remote.AccionEnLinea
import cl.duoc.cmqsalud.data.remote.DocumentosEnLineaApi
import cl.duoc.cmqsalud.data.remote.MesaDocumental
import cl.duoc.cmqsalud.data.remote.RegistroEnLinea
import cl.duoc.cmqsalud.model.AdjuntoDocumento
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.ReglasRevision
import cl.duoc.cmqsalud.model.SeguimientoDocumento
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import retrofit2.HttpException
import java.io.IOException
import java.util.UUID

class DocumentoEnLineaRepository(
    private val contexto: Context,
    private val api: DocumentosEnLineaApi,
    private val autorizacion: suspend () -> String
) : FuenteDocumental {
    private val _mesa = MutableStateFlow<MesaDocumental?>(null)
    val mesa = _mesa.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val errorConexion = _error.asStateFlow()
    private var cargaPendiente: Pair<Documento, String>? = null

    suspend fun mantenerMesa() {
        while (currentCoroutineContext().isActive) {
            try {
                val codigo = actualizarMesa(_mesa.value?.version)
                _error.value = null
                // Un 204 normalmente llega al finalizar la espera del servidor.
                if (codigo == 204) delay(200L)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (error is HttpException && error.code() in setOf(401, 403, 404)) _mesa.value = null
                _error.value = when (error) {
                    is HttpException -> when (error.code()) {
                        401 -> "Ingresa de nuevo al grupo para abrir Documentos."
                        403 -> "Esta cuenta no tiene acceso a Documentos del grupo. Consulta al administrador."
                        404 -> "Para abrir Documentos en línea, conecta la app al servidor actualizado."
                        else -> "No hay conexión con Documentos. Volveremos a intentar."
                    }
                    else -> "No hay conexión con Documentos. Volveremos a intentar."
                }
                delay(2_000L)
            }
        }
    }

    internal suspend fun actualizarMesa(version: String? = null): Int {
        val respuesta = api.observar(autorizacion(), version)
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        respuesta.body()?.let { _mesa.value = it }
        return respuesta.code()
    }

    override fun observarTodos() = mesa.map { datos ->
        datos?.documentos.orEmpty().map { it.documento }.filter { it.deletedAt == null }
    }

    override fun observarPorId(id: Int) = observarTodos().map { docs -> docs.firstOrNull { it.id == id } }
    override fun observarHistorial(id: Int) = mesa.map { it?.historial.orEmpty().filter { e -> e.documentoId == id } }
    override fun observarCambios(id: Int) = mesa.map { it?.cambios.orEmpty().filter { c -> c.documentoId == id } }
    override fun observarAuditoriaGlobal() = mesa.map { datos ->
        datos?.takeIf { it.cuenta.rol == RolDemo.ADMINISTRADOR }?.historial.orEmpty()
    }

    override fun observarSeguimiento() = mesa.map { datos ->
        datos ?: return@map emptyList()
        val fichas = datos.documentos.associateBy { it.documento.id }
        datos.cambios.mapNotNull { cambio ->
            val ficha = fichas[cambio.documentoId] ?: return@mapNotNull null
            if (ficha.revisar || cambio.solicitanteId == datos.cuenta.id) {
                SeguimientoDocumento(ficha.documento, cambio)
            } else null
        }
    }

    override fun observarDocumentosPorRevisar() = mesa.map { datos ->
        val correcciones = datos?.cambios.orEmpty().filter { it.estado == ReglasRevision.PENDIENTE }
            .mapTo(mutableSetOf()) { it.documentoId }
        datos?.documentos.orEmpty().filter {
            it.revisar && it.documento.deletedAt == null && it.documento.estado == ReglasRevision.PENDIENTE &&
                it.documento.id !in correcciones
        }.map { it.documento }
    }

    override fun observarDecisionesDocumento() = mesa.map { datos ->
        datos ?: return@map emptyList()
        val titular = datos.cuenta.id
        val publicaciones = datos.cambios.filter { it.estado == ReglasRevision.APROBADO && it.solicitanteId == titular }
            .mapTo(mutableSetOf()) { it.documentoId to it.fechaRevision }
        datos.documentos.map { it.documento }.filter {
            it.deletedAt == null && (it.creadoPorId == titular || it.titularId == titular) &&
                it.fechaRevision != null && it.estado != ReglasRevision.PENDIENTE &&
                (it.id to it.fechaRevision) !in publicaciones
        }
    }

    override fun observarPapelera() = mesa.map { datos ->
        val retiros = datos?.historial.orEmpty().filter { it.accion == "ELIMINACIÓN" }
            .distinctBy { it.documentoId }.associateBy { it.documentoId }
        datos?.documentos.orEmpty().filter { it.retirar && it.documento.deletedAt != null }
            .map { DocumentoEnPapelera(it.documento, it.borrar, retiros[it.documento.id]?.motivoRetiro) }
    }

    override fun observarMovimientos() = mesa.map { it?.movimientos.orEmpty() }

    override fun titularesDeCarga() = _mesa.value?.titulares.orEmpty()
    override fun tiposDeCarga() = _mesa.value?.cuenta?.let(AlcanceDocumental::tiposDeCarga).orEmpty()
    private fun ficha(id: Int) = _mesa.value?.documentos?.firstOrNull { it.documento.id == id }
    override fun puedeSolicitar(documento: Documento) = ficha(documento.id)?.corregir == true
    override fun puedeRevisar(documento: Documento) = ficha(documento.id)?.revisar == true
    override fun puedeRetirar(documento: Documento) = ficha(documento.id)?.retirar == true

    override suspend fun guardar(documento: Documento, operacion: String?): Long {
        val clave = documento.copy(fechaCarga = 0, fechaModificacion = 0)
        val idOperacion = operacion ?: cargaPendiente?.takeIf { it.first == clave }?.second ?: UUID.randomUUID().toString()
        cargaPendiente = clave to idOperacion
        val adjuntos = withContext(Dispatchers.IO) { ArchivosEnLinea.preparar(contexto, documento.archivos()) }
        val registro = RegistroEnLinea(idOperacion, documento.titularId, documento.tipo,
            documento.nombre, documento.descripcion, adjuntos, documento.gestion())
        val confirmacion = if (documento.antecedenteSensible) {
            enServidor("Actualiza el servidor para registrar antecedentes sensibles.") {
                api.guardarSensible(autorizacion(), registro)
            }
        } else {
            enServidor { api.guardar(autorizacion(), registro) }
        }
        cargaPendiente = null
        return confirmacion.id.toLong()
    }

    override suspend fun actualizar(documento: Documento, reenvioDe: Long?): Boolean {
        val adjuntos = withContext(Dispatchers.IO) {
            ArchivosEnLinea.preparar(contexto, documento.archivos(), documento.id)
        }
        ejecutar(documento.id, AccionEnLinea("corregir", documento.fechaModificacion, reenvio = reenvioDe,
            nombre = documento.nombre, descripcion = documento.descripcion, adjuntos = adjuntos,
            gestion = documento.gestion()))
        return true
    }

    override suspend fun revisar(id: Int, cambioId: Long?, nuevoEstado: String, observacion: String): Boolean {
        ejecutar(id, AccionEnLinea("revisar", revision(id), estado = nuevoEstado, motivo = observacion, cambioId = cambioId))
        return true
    }

    override suspend fun rectificarDecision(id: Int, estadoVisto: String, fechaModificacionVista: Long, observacion: String): Boolean {
        ejecutar(id, AccionEnLinea("rectificar", fechaModificacionVista, motivo = observacion))
        return true
    }

    override suspend fun eliminar(documento: Documento, motivo: String) =
        ejecutar(documento.id, AccionEnLinea("retirar", documento.fechaModificacion, motivo = motivo.trim()))

    override suspend fun restaurar(id: Int): Boolean {
        ejecutar(id, AccionEnLinea("restaurar", revision(id)))
        return true
    }

    override suspend fun borrarDefinitivamente(id: Int): Boolean {
        ejecutar(id, AccionEnLinea("borrar", revision(id)))
        return true
    }

    override suspend fun abrirAdjunto(archivo: AdjuntoDocumento): Uri {
        val referencia = requireNotNull(ReferenciaAdjuntoEnLinea.de(archivo.uri)) { "El adjunto no está disponible." }
        val respuesta = enServidor { api.descargar(autorizacion(), referencia.documento, referencia.archivo) }
        return respuesta.use { withContext(Dispatchers.IO) { ArchivosEnLinea.guardarTemporal(contexto, respuesta) } }
    }

    private fun revision(id: Int) = ficha(id)?.documento?.fechaModificacion ?: error("El documento ya no está disponible.")

    private suspend fun ejecutar(id: Int, accion: AccionEnLinea) = enServidor { api.ejecutar(autorizacion(), id, accion) }

    private suspend fun <T> enServidor(mensajeRutaAusente: String? = null, pedir: suspend () -> T): T = try {
        pedir()
    } catch (error: HttpException) {
        val explicacion = runCatching {
            error.response()?.errorBody()?.use { cuerpo ->
                val texto = CharArray(2_048)
                val leidos = cuerpo.charStream().read(texto)
                if (leidos > 0) JSONObject(String(texto, 0, leidos)).optString("mensaje").takeIf(String::isNotBlank) else null
            }
        }.getOrNull()
        val rutaAusente = error.code() == 404 && (explicacion == null || explicacion == "Ruta no encontrada")
        error(mensajeRutaAusente?.takeIf { rutaAusente } ?: explicacion ?: "No se pudo completar la acción en Documentos.")
    } catch (_: IOException) {
        error("Se perdió la conexión. Vuelve a intentar cuando el servidor esté disponible.")
    }
}
