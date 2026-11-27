package cl.duoc.cmqsalud.viewmodel

import android.os.SystemClock
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cl.duoc.cmqsalud.data.EquipoRepository
import cl.duoc.cmqsalud.data.remote.AdjuntoGrupo
import cl.duoc.cmqsalud.data.remote.DocumentoGrupo
import cl.duoc.cmqsalud.data.remote.EnvioEquipo
import cl.duoc.cmqsalud.data.remote.GrupoEquipo
import cl.duoc.cmqsalud.data.remote.PerfilEquipoRemoto
import cl.duoc.cmqsalud.data.remote.VinculoEquipo
import cl.duoc.cmqsalud.model.MensajeEquipo
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.ReferenciaMensaje
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException
import java.io.IOException
import java.util.UUID

data class EstadoGrupoCompartido(
    val miembroId: String? = null,
    val grupo: GrupoEquipo? = null,
    val sinConexion: Boolean = false
)

data class EstadoAccionEquipo(val ejecutando: Boolean = false, val error: String? = null)

data class EstadoDocumentosGrupo(
    val documentos: List<DocumentoGrupo> = emptyList(),
    val consultado: Boolean = false,
    val operando: Boolean = false,
    val error: String? = null
)

class EquipoViewModel(
    private val repositorio: EquipoRepository,
    val usuarioId: String
) : ViewModel() {
    val grupoLocal = repositorio.grupoLocal(usuarioId)
    val servicioConfigurado = repositorio.servicioConfigurado
    private val vinculo = MutableStateFlow(repositorio.leerVinculo(usuarioId))
    private val _compartido = MutableStateFlow(EstadoGrupoCompartido(miembroId = vinculo.value?.id))
    val compartido = _compartido.asStateFlow()
    private val _accion = MutableStateFlow(EstadoAccionEquipo())
    val accion = _accion.asStateFlow()
    private val _chatVisible = MutableStateFlow(false)
    val chatVisible = _chatVisible.asStateFlow()
    private val _abrirChat = MutableStateFlow(false)
    val abrirChatSolicitado = _abrirChat.asStateFlow()
    private val _enviosFallidos = MutableStateFlow<List<EnvioEquipo>>(emptyList())
    val enviosFallidos = _enviosFallidos.asStateFlow()
    private val _documentosGrupo = MutableStateFlow(EstadoDocumentosGrupo())
    val documentosGrupo = _documentosGrupo.asStateFlow()
    private val sincronizacion = Mutex()
    private val consultaDocumentos = Mutex()
    private var ultimaEdicion: Long? = null

    suspend fun mantenerPresencia() {
        vinculo.collectLatest { registro ->
            if (registro == null) return@collectLatest
            var perfilEnviado: PerfilEquipoRemoto? = null
            var proximaPresencia = 0L
            var escrituraPublicada = false
            try {
                while (true) {
                    sincronizacion.withLock {
                        try {
                            val ahora = SystemClock.elapsedRealtime()
                            val escribiendo = ultimaEdicion?.let { ahora - it < 4_500L } == true
                            if (ahora >= proximaPresencia || escribiendo != escrituraPublicada) {
                                perfilEnviado = repositorio.presencia(usuarioId, registro, perfilEnviado, escribiendo)
                                escrituraPublicada = escribiendo
                                proximaPresencia = SystemClock.elapsedRealtime() + 5_000L
                            }
                            val grupo = repositorio.consultar(usuarioId, registro)
                            _compartido.value = EstadoGrupoCompartido(registro.id, grupo)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            perfilEnviado = null
                            proximaPresencia = 0L
                            if (error is HttpException && error.code() == 401) {
                                abandonarVinculo()
                                _accion.update { it.copy(error = "La invitación ya no está vigente. Puedes ingresar otra.") }
                            } else {
                                _compartido.update { it.copy(sinConexion = true) }
                            }
                        }
                    }
                    delay(2_500)
                }
            } finally {
                _compartido.update { if (it.miembroId == registro.id) it.copy(sinConexion = true) else it }
                withContext(NonCancellable) {
                    withTimeoutOrNull(3_000) {
                        try {
                            repositorio.desconectar(registro)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            // El servidor vence la presencia aunque falle el aviso de salida.
                        }
                    }
                }
            }
        }
    }

    fun unirse(codigo: String, alias: String, alUnirse: () -> Unit) = actuar {
        check(vinculo.value == null)
        val nuevo = repositorio.unirse(usuarioId, codigo, alias)
        _enviosFallidos.value = emptyList()
        _compartido.value = EstadoGrupoCompartido(nuevo.id)
        vinculo.value = nuevo
        alUnirse()
    }

    fun enviar(texto: String, respuesta: ReferenciaMensaje?, alEnviar: (String) -> Unit): Boolean {
        val contenido = MensajeEquipo.normalizar(texto) ?: return false
        return intentarEnviar(EnvioEquipo(UUID.randomUUID().toString(), contenido, respuesta), alEnviar)
    }

    fun reintentar(id: String, alEnviar: (String) -> Unit) {
        _enviosFallidos.value.firstOrNull { it.id == id }?.let { intentarEnviar(it, alEnviar) }
    }

    fun descartarEnvio(id: String) {
        _enviosFallidos.update { lista -> lista.filterNot { it.id == id } }
    }

    private fun intentarEnviar(envio: EnvioEquipo, alEnviar: (String) -> Unit): Boolean {
        val registro = vinculo.value
        return actuar(alFallar = {
            if (vinculo.value == registro) {
                _enviosFallidos.update { fallidos ->
                    if (fallidos.any { it.id == envio.id }) fallidos else fallidos + envio
                }
            }
        }) {
            check(vinculo.value == registro) { "Cambió el grupo. Vuelve a enviar el mensaje." }
            if (registro == null) {
                repositorio.enviarLocal(usuarioId, envio)
            } else {
                val grupo = repositorio.enviarRemoto(usuarioId, registro, envio)
                _compartido.value = EstadoGrupoCompartido(registro.id, grupo)
            }
            descartarEnvio(envio.id)
            alEnviar(envio.id)
        }
    }

    fun salir(alSalir: () -> Unit) = actuar {
        val registro = vinculo.value ?: return@actuar
        try {
            repositorio.salir(usuarioId, registro)
        } catch (error: HttpException) {
            if (error.code() != 401) throw error
        }
        abandonarVinculo()
        alSalir()
    }

    fun limpiarError() {
        _accion.update { it.copy(error = null) }
    }

    fun mostrarChat(visible: Boolean) {
        _chatVisible.value = visible
        if (!visible) ultimaEdicion = null
    }

    fun editarMensaje(escribiendo: Boolean) {
        ultimaEdicion = if (escribiendo && _chatVisible.value) SystemClock.elapsedRealtime() else null
    }

    fun abrirChat() {
        _abrirChat.value = true
    }

    fun consumirAperturaChat() {
        _abrirChat.value = false
    }

    fun puedePublicar(documento: Documento) = repositorio.puedePublicar(usuarioId, documento)

    suspend fun actualizarDocumentos() = consultaDocumentos.withLock {
        val registro = vinculo.value ?: return@withLock
        try {
            val documentos = repositorio.consultarDocumentos(usuarioId, registro)
            if (vinculo.value == registro) _documentosGrupo.update {
                it.copy(documentos = documentos, consultado = true, error = null)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (vinculo.value == registro) _documentosGrupo.update {
                it.copy(consultado = true, error = explicarDocumento(error))
            }
        }
    }

    fun publicar(documento: Documento, resultado: (Result<Unit>) -> Unit) = operarDocumento(resultado) {
        repositorio.publicar(usuarioId, it, documento)
    }

    fun abrirAdjunto(documento: DocumentoGrupo, adjunto: AdjuntoGrupo, resultado: (Result<Uri>) -> Unit) =
        operarDocumento(resultado) { repositorio.abrirAdjunto(usuarioId, it, documento, adjunto) }

    fun retirarDocumento(documento: DocumentoGrupo, resultado: (Result<Unit>) -> Unit) = operarDocumento(resultado) {
        repositorio.retirarDocumento(usuarioId, it, documento)
        actualizarDocumentos()
    }

    private fun <T> operarDocumento(resultado: (Result<T>) -> Unit, operar: suspend (VinculoEquipo) -> T) {
        if (_documentosGrupo.value.operando) return
        val registro = vinculo.value
        if (registro == null) {
            resultado(Result.failure(IllegalStateException("Únete al grupo compartido para continuar.")))
            return
        }
        _documentosGrupo.update { it.copy(operando = true) }
        viewModelScope.launch {
            val respuesta = try {
                Result.success(operar(registro))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(IllegalStateException(explicarDocumento(error)))
            } finally {
                if (vinculo.value == registro) _documentosGrupo.update { it.copy(operando = false) }
            }
            if (vinculo.value == registro) resultado(respuesta)
        }
    }

    private fun explicarDocumento(error: Exception): String = when (error) {
        is HttpException -> when (error.code()) {
            400 -> "Revisa el nombre, la descripción y el formato de los adjuntos."
            401 -> "La invitación ya no está vigente."
            403 -> "El tipo de documento no se puede compartir con el grupo."
            404 -> "La copia ya no está disponible o el servidor de prueba requiere actualización."
            409 -> "El grupo alcanzó el límite de copias compartidas."
            413 -> "Los adjuntos superan 8 MB en total."
            else -> "El servidor no pudo completar la operación."
        }
        is IOException -> "No se pudo conectar. Inténtalo de nuevo."
        is IllegalArgumentException, is IllegalStateException -> error.message ?: "Revisa el documento."
        else -> "No se pudo completar la operación."
    }

    private suspend fun abandonarVinculo() {
        repositorio.borrarVinculo(usuarioId)
        _enviosFallidos.value = emptyList()
        _documentosGrupo.value = EstadoDocumentosGrupo()
        _compartido.value = EstadoGrupoCompartido()
        vinculo.value = null
    }

    private fun actuar(alFallar: () -> Unit = {}, operacion: suspend () -> Unit): Boolean {
        if (_accion.value.ejecutando) return false
        _accion.value = EstadoAccionEquipo(ejecutando = true)
        viewModelScope.launch {
            try {
                sincronizacion.withLock { operacion() }
                _accion.value = EstadoAccionEquipo()
            } catch (error: CancellationException) {
                _accion.value = EstadoAccionEquipo()
                throw error
            } catch (error: Exception) {
                alFallar()
                _accion.value = EstadoAccionEquipo(error = when (error) {
                    is HttpException -> when (error.code()) {
                        403 -> "La invitación no es válida, venció o ya se usó."
                        404 -> "El servicio de prueba todavía no tiene un grupo compartido."
                        else -> "No se pudo completar la operación (HTTP ${error.code()})."
                    }
                    is IOException -> "No se pudo conectar. Revisa la red y vuelve a intentar."
                    is IllegalArgumentException -> error.message ?: "Revisa los datos ingresados."
                    else -> "No se pudo completar la operación. Inténtalo de nuevo."
                })
            }
        }
        return true
    }
}

class EquipoViewModelFactory(
    private val repositorio: EquipoRepository,
    private val id: String
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass == EquipoViewModel::class.java)
        return EquipoViewModel(repositorio, id) as T
    }
}
