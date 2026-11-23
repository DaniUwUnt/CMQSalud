package cl.duoc.cmqsalud.viewmodel

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cl.duoc.cmqsalud.data.EquipoRepository
import cl.duoc.cmqsalud.data.remote.EnvioEquipo
import cl.duoc.cmqsalud.data.remote.GrupoEquipo
import cl.duoc.cmqsalud.data.remote.PerfilEquipoRemoto
import cl.duoc.cmqsalud.data.remote.VinculoEquipo
import cl.duoc.cmqsalud.model.MensajeEquipo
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
    private val sincronizacion = Mutex()
    private var pendiente: EnvioEquipo? = null

    suspend fun mantenerPresencia() {
        vinculo.collectLatest { registro ->
            if (registro == null) return@collectLatest
            var perfilEnviado: PerfilEquipoRemoto? = null
            var proximaPresencia = 0L
            try {
                while (true) {
                    sincronizacion.withLock {
                        try {
                            if (SystemClock.elapsedRealtime() >= proximaPresencia) {
                                perfilEnviado = repositorio.presencia(usuarioId, registro, perfilEnviado)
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
        pendiente = null
        _compartido.value = EstadoGrupoCompartido(nuevo.id)
        vinculo.value = nuevo
        alUnirse()
    }

    fun enviar(texto: String, alEnviar: (String) -> Unit) = actuar {
        val contenido = requireNotNull(MensajeEquipo.normalizar(texto)) { "Escribe un mensaje de hasta 500 caracteres." }
        val envio = pendiente?.takeIf { it.texto == contenido }
            ?: EnvioEquipo(UUID.randomUUID().toString(), contenido).also { pendiente = it }
        val registro = vinculo.value
        if (registro == null) {
            repositorio.enviarLocal(usuarioId, envio)
        } else {
            val grupo = repositorio.enviarRemoto(usuarioId, registro, envio)
            _compartido.value = EstadoGrupoCompartido(registro.id, grupo)
        }
        pendiente = null
        alEnviar(envio.id)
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
    }

    fun abrirChat() {
        _abrirChat.value = true
    }

    fun consumirAperturaChat() {
        _abrirChat.value = false
    }

    private suspend fun abandonarVinculo() {
        repositorio.borrarVinculo(usuarioId)
        pendiente = null
        _compartido.value = EstadoGrupoCompartido()
        vinculo.value = null
    }

    private fun actuar(operacion: suspend () -> Unit) {
        if (_accion.value.ejecutando) return
        _accion.value = EstadoAccionEquipo(ejecutando = true)
        viewModelScope.launch {
            try {
                sincronizacion.withLock { operacion() }
                _accion.value = EstadoAccionEquipo()
            } catch (error: CancellationException) {
                _accion.value = EstadoAccionEquipo()
                throw error
            } catch (error: Exception) {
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
