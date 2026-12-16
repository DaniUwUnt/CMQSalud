package cl.duoc.cmqsalud.viewmodel

import cl.duoc.cmqsalud.data.errorInvitacion
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cl.duoc.cmqsalud.data.EquipoRepository
import cl.duoc.cmqsalud.data.INTERVALO_CHAT_MS
import cl.duoc.cmqsalud.data.remote.EnvioEquipo
import cl.duoc.cmqsalud.data.remote.GrupoEquipo
import cl.duoc.cmqsalud.data.remote.PerfilEquipoRemoto
import cl.duoc.cmqsalud.data.remote.VinculoEquipo
import cl.duoc.cmqsalud.model.MensajeEquipo
import cl.duoc.cmqsalud.model.ReferenciaMensaje
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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

class EquipoViewModel(
    private val repositorio: EquipoRepository,
    val usuarioId: String
) : ViewModel() {
    val grupoLocal = repositorio.grupoLocal(usuarioId)
    val servicioConfigurado = repositorio.servicioConfigurado
    val accesoDirecto = repositorio.accesoDirecto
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
    private val sincronizacion = Mutex()
    private var ultimaEdicion: Long? = null

    suspend fun mantenerPresencia() {
        sincronizacion.withLock {
            val guardado = withContext(Dispatchers.IO) { repositorio.leerVinculo(usuarioId) }
            if (vinculo.value != guardado) registrarVinculo(guardado)
        }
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
                                abandonarVinculo(registro)
                                _accion.update { it.copy(error = "La cuenta se desconectó del grupo. Vuelve a ingresar si sigue habilitada.") }
                            } else {
                                _compartido.update { it.copy(sinConexion = true) }
                            }
                        }
                    }
                    delay(INTERVALO_CHAT_MS)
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

    val nombreDeCuenta get() = repositorio.nombreDeCuenta(usuarioId)
    fun requiereConfirmacionInvitacion() = repositorio.requiereConfirmacion(usuarioId)

    fun conectar(clave: String, invitacion: String?, alConectar: () -> Unit) = actuar(
        mensajeDenegado = when {
            invitacion != null -> "La invitación no es válida, venció o se completaron sus cupos."
            accesoDirecto -> "El servidor solicita una invitación. Pide al administrador revisar la sala."
            else -> "El servidor solicita una invitación. Si tienes un código, toca «Tengo una invitación»."
        }
    ) {
        check(vinculo.value == null)
        val nuevo = if (invitacion == null) repositorio.conectar(usuarioId, clave)
            else repositorio.unirse(usuarioId, invitacion, clave)
        registrarVinculo(nuevo)
        alConectar()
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
        abandonarVinculo(registro)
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

    private suspend fun abandonarVinculo(registro: VinculoEquipo) {
        repositorio.borrarVinculo(usuarioId, registro)
        registrarVinculo(null)
    }

    private fun registrarVinculo(registro: VinculoEquipo?) {
        _enviosFallidos.value = emptyList()
        _compartido.value = EstadoGrupoCompartido(miembroId = registro?.id)
        vinculo.value = registro
    }

    private fun actuar(
        alFallar: () -> Unit = {},
        mensajeDenegado: String = "Tu cuenta no tiene permiso para realizar esta acción.",
        operacion: suspend () -> Unit
    ): Boolean {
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
                        401 -> "La sala no pudo confirmar tu cuenta. Revisa la contraseña o consulta al administrador."
                        403 -> error.errorInvitacion() ?: mensajeDenegado
                        404 -> "Conéctate a la versión del servidor que admite cuentas de Equipo."
                        502, 503, 530 -> "La sala de Equipo no responde. Pide al administrador verificar el servidor y su enlace."
                        429 -> "Espera un minuto antes de volver a intentar."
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
