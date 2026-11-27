package cl.duoc.cmqsalud.viewmodel

import android.util.Patterns
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cl.duoc.cmqsalud.data.AuthRepository
import cl.duoc.cmqsalud.data.AccesoBiometrico
import cl.duoc.cmqsalud.data.CuentaRapida
import cl.duoc.cmqsalud.data.DatosRegistroUsuario
import cl.duoc.cmqsalud.model.ValidacionRut
import cl.duoc.cmqsalud.model.ContrasenaRegistro
import cl.duoc.cmqsalud.model.RegionesComunasChile
import cl.duoc.cmqsalud.data.CuentaAdministrable
import cl.duoc.cmqsalud.data.EventoAdmin
import cl.duoc.cmqsalud.data.RolDemo
import cl.duoc.cmqsalud.data.ContratoDemo
import cl.duoc.cmqsalud.data.necesitaUnidad
import cl.duoc.cmqsalud.data.UsuarioDemo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.crypto.Cipher

data class AuthUiState(
    val usuario: UsuarioDemo? = null,
    val procesando: Boolean = false,
    val nombreError: String? = null,
    val correoError: String? = null,
    val claveError: String? = null,
    val confirmarError: String? = null,
    val mensaje: String? = null,
    val erroresRegistro: Map<String, String> = emptyMap(),
    val cuentaRapida: CuentaRapida? = null,
    val modoIngreso: ModoIngreso = ModoIngreso.RAPIDO,
    val versionFoto: Long = 0L
)

enum class ModoIngreso { RAPIDO, CONTRASENA_RECORDADA }

data class AdministracionUiState(
    val cuentas: List<CuentaAdministrable> = emptyList(),
    val auditoria: List<EventoAdmin> = emptyList(),
    val procesando: Boolean = false,
    val mensaje: String? = null
)

enum class AccionAdmin { DESHABILITAR, REACTIVAR }

class AuthViewModel(internal val repository: AuthRepository) : ViewModel() {
    private val _estado = MutableStateFlow(AuthUiState(
        usuario = repository.sesionInicial(), cuentaRapida = repository.cuentaRapida()
    ))
    val estado: StateFlow<AuthUiState> = _estado.asStateFlow()
    private var operacionBiometrica: AccesoBiometrico.Operacion? = null

    private val _administracion = MutableStateFlow(AdministracionUiState())
    val administracion: StateFlow<AdministracionUiState> = _administracion.asStateFlow()

    fun actualizarCuentasAdmin() {
        val admin = _estado.value.usuario
        if (admin?.rol != RolDemo.ADMINISTRADOR) {
            _administracion.value = AdministracionUiState(mensaje = "Acceso denegado.")
            return
        }
        _administracion.update {
            it.copy(
                cuentas = repository.listarCuentas(admin.correo),
                auditoria = repository.listarAuditoria(admin.correo)
            )
        }
    }

    fun ejecutarAccionAdmin(correo: String, accion: AccionAdmin) {
        if (_administracion.value.procesando) return
        val administrador = _estado.value.usuario
        if (administrador?.rol != RolDemo.ADMINISTRADOR) {
            _administracion.update { it.copy(mensaje = "Acceso denegado.") }
            return
        }
        _administracion.update { it.copy(procesando = true, mensaje = null) }
        viewModelScope.launch {
            val error = withContext(Dispatchers.IO) {
                when (accion) {
                    AccionAdmin.DESHABILITAR -> repository.cambiarEstado(administrador.correo, correo, false)
                    AccionAdmin.REACTIVAR -> repository.cambiarEstado(administrador.correo, correo, true)
                }
            }
            _administracion.update {
                it.copy(
                    procesando = false,
                    mensaje = error ?: "Cambio realizado correctamente.",
                    cuentas = repository.listarCuentas(administrador.correo),
                    auditoria = repository.listarAuditoria(administrador.correo)
                )
            }
        }
    }

    fun limpiarErrores() {
        _estado.update {
            it.copy(nombreError = null, correoError = null, claveError = null,
                confirmarError = null, mensaje = null, erroresRegistro = emptyMap())
        }
    }

    fun iniciarSesion(correo: String, clave: String) {
        val correoErr = if (!Patterns.EMAIL_ADDRESS.matcher(correo.trim()).matches())
            "Ingresa un correo electrónico válido." else null
        iniciar(correoErr, clave) { repository.iniciarSesion(correo, clave) }
    }

    fun iniciarSesionRecordada(clave: String) {
        val id = _estado.value.cuentaRapida?.id ?: return
        iniciar(null, clave) { repository.iniciarSesionRecordada(id, clave) }
    }

    private fun iniciar(correoErr: String?, clave: String, autenticar: () -> String?) {
        if (_estado.value.procesando) return
        val claveErr = if (clave.isBlank()) "La contraseña es obligatoria." else null
        _estado.update {
            it.copy(correoError = correoErr, claveError = claveErr, mensaje = null)
        }
        if (correoErr != null || claveErr != null) return

        _estado.update { it.copy(procesando = true) }
        viewModelScope.launch {
            val error = withContext(Dispatchers.Default) { autenticar() }
            _estado.update {
                it.copy(procesando = false, usuario = if (error == null) repository.sesionActual() else null,
                    mensaje = error, cuentaRapida = repository.cuentaRapida())
            }
        }
    }

    fun biometriaDisponible() = repository.biometriaDisponible()

    fun cambiarModoIngreso(modo: ModoIngreso) {
        limpiarErrores()
        _estado.update { it.copy(modoIngreso = modo) }
    }

    fun prepararBiometria(clave: String?, mostrar: (Cipher, Boolean) -> Unit) {
        if (_estado.value.procesando) return
        if (!biometriaDisponible()) {
            _estado.update { it.copy(mensaje = "Configura una biometría compatible en Ajustes de Android o usa tu contraseña.") }
            return
        }
        _estado.update { it.copy(procesando = true, mensaje = null) }
        viewModelScope.launch {
            val resultado = withContext(Dispatchers.Default) {
                runCatching { repository.prepararBiometria(clave) }
            }
            resultado.onSuccess { operacion ->
                operacionBiometrica = operacion
                runCatching { mostrar(operacion.cipher, operacion.alta) }.onFailure {
                    cancelarBiometria("No se pudo abrir el diálogo de Android.")
                }
            }.onFailure { error ->
                _estado.update {
                    it.copy(procesando = false, mensaje = if (error is IllegalArgumentException) {
                        error.message ?: "Revisa la contraseña."
                    } else "El acceso rápido no está disponible. Entra con tu contraseña y vuelve a configurarlo.")
                }
            }
        }
    }

    fun finalizarBiometria(cipher: Cipher?) {
        val operacion = operacionBiometrica ?: return
        operacionBiometrica = null
        viewModelScope.launch {
            val completa = withContext(Dispatchers.IO) {
                runCatching { repository.finalizarBiometria(operacion, checkNotNull(cipher)) }
                    .onFailure { repository.cancelarBiometria(operacion) }.isSuccess
            }
            _estado.update {
                it.copy(procesando = false, usuario = repository.sesionActual(),
                    cuentaRapida = repository.cuentaRapida(),
                    mensaje = when {
                        completa && operacion.alta -> "Acceso biométrico activado en este dispositivo."
                        completa -> null
                        else -> "No se pudo confirmar el acceso. Usa tu contraseña y revisa la configuración."
                    })
            }
        }
    }

    fun cancelarBiometria(mensaje: String? = null, usarContrasena: Boolean = false) {
        val operacion = operacionBiometrica ?: return
        operacionBiometrica = null
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.cancelarBiometria(operacion) }
            _estado.update {
                it.copy(procesando = false, mensaje = mensaje,
                    modoIngreso = if (usarContrasena && !operacion.alta) ModoIngreso.CONTRASENA_RECORDADA
                    else it.modoIngreso)
            }
        }
    }

    fun quitarBiometria() = operar(onResultado = { error ->
        _estado.update {
            if (error == null) it.copy(
                modoIngreso = ModoIngreso.RAPIDO, correoError = null, claveError = null,
                mensaje = "Acceso rápido desactivado."
            ) else it.copy(mensaje = error)
        }
    }) {
        repository.quitarBiometria()
        null
    }

    suspend fun fotoActual(id: String) = withContext(Dispatchers.IO) { repository.fotoActual(id) }

    fun actualizarFoto(uri: Uri?, onResultado: (String?) -> Unit) {
        val usuario = _estado.value.usuario ?: return
        operar(onResultado = { error ->
            if (error == null) _estado.update { it.copy(versionFoto = it.versionFoto + 1) }
            onResultado(error)
        }) { repository.actualizarFoto(usuario.id, uri) }
    }

    fun requiereConfiguracion() = repository.requiereConfiguracion()
    val solicitudesDatos = repository.cambios.map { repository.solicitudesDatos() }
    val lecturaAvisos = repository.cambios.map { repository.lecturaAvisos() }
    fun marcarAvisosVistos() = repository.marcarAvisosVistos()

    fun cambiarPermisos(
        correo: String, rol: RolDemo, unidad: String, contrato: ContratoDemo, sensible: Boolean,
        cargo: String, onResultado: (String?) -> Unit
    ) = operar(onResultado) {
        val responsable = repository.sesionActual() ?: error("Inicia sesión.")
        repository.cambiarPermisos(responsable.correo, correo, rol, unidad, contrato, sensible, cargo)
    }

    fun cambiarCorreo(correo: String, correoNuevo: String, onResultado: (String?) -> Unit) = operar(onResultado) {
        val responsable = repository.sesionActual() ?: error("Inicia sesión.")
        repository.cambiarCorreo(responsable.correo, correo, correoNuevo)
    }

    fun guardarContacto(celular: String, fijo: String, onResultado: (String?) -> Unit) =
        operar(onResultado) { repository.actualizarContacto(celular, fijo) }

    fun solicitarDatos(nombre: String, rut: String, onResultado: (String?) -> Unit) =
        operar(onResultado) { repository.solicitarDatos(nombre, rut) }

    fun revisarDatos(id: String, estado: String, motivo: String, onResultado: (String?) -> Unit) =
        operar(onResultado) { repository.revisarDatos(id, estado, motivo) }

    private fun operar(onResultado: (String?) -> Unit, accion: () -> String?) {
        if (_estado.value.procesando) return
        _estado.update { it.copy(procesando = true) }
        viewModelScope.launch {
            val error = withContext(Dispatchers.IO) {
                runCatching(accion).getOrElse { it.message ?: "No se pudo guardar el cambio." }
            }
            _estado.update {
                it.copy(procesando = false, usuario = repository.sesionActual(), cuentaRapida = repository.cuentaRapida())
            }
            if (error == null && _estado.value.usuario?.rol == RolDemo.ADMINISTRADOR) actualizarCuentasAdmin()
            onResultado(error)
        }
    }

    fun registrar(
        datos: DatosRegistroUsuario, clave: String, confirmacion: String,
        configurar: Boolean, onCreada: () -> Unit
    ) {
        if (_estado.value.procesando) return
        val errores = mutableMapOf<String, String>()
        if (!configurar && datos.rol.necesitaUnidad() && datos.unidad.isBlank())
            errores["unidad"] = "Indica la unidad asignada."
        if (datos.nombres.trim().length < 2) errores["nombres"] = "Ingresa tu nombre o nombres."
        if (datos.apellidoPaterno.isBlank()) errores["apellidoPaterno"] = "El apellido paterno es obligatorio."
        if (datos.apellidoMaterno.isBlank()) errores["apellidoMaterno"] = "El apellido materno es obligatorio."
        if (!ValidacionRut.valido(datos.rut)) errores["rut"] = "Revisa el formato y el dígito verificador del RUT."
        if (!Patterns.EMAIL_ADDRESS.matcher(datos.correo.trim()).matches())
            errores["correo"] = "Ingresa un correo electrónico válido."
        if (!Regex("\\+569[0-9]{8}").matches(datos.celular))
            errores["celular"] = "Ingresa los 8 dígitos después de +569."
        if (datos.fijo.isNotBlank() && !Regex("\\+56[0-9]{8,10}").matches(datos.fijo))
            errores["fijo"] = "Usa formato +56 y entre 8 y 10 dígitos."
        if (!RegionesComunasChile.regionValida(datos.region))
            errores["region"] = "Selecciona una región."
        if (!RegionesComunasChile.comunaValida(datos.region, datos.comuna))
            errores["comuna"] = "Selecciona una comuna de la región indicada."
        if (!ContrasenaRegistro.valida(clave)) errores["clave"] = ContrasenaRegistro.REQUISITOS
        if (clave != confirmacion || confirmacion.isBlank())
            errores["confirmacion"] = "Las contraseñas no coinciden."
        _estado.update { it.copy(erroresRegistro = errores, mensaje = null) }
        if (errores.isNotEmpty()) return

        _estado.update { it.copy(procesando = true) }
        viewModelScope.launch {
            val error = withContext(Dispatchers.Default) { repository.registrar(datos, clave, configurar) }
            val erroresTelefono = when (error) {
                AuthRepository.ERROR_CELULAR_DUPLICADO -> mapOf("celular" to error)
                AuthRepository.ERROR_FIJO_DUPLICADO -> mapOf("fijo" to error)
                else -> emptyMap()
            }
            _estado.update {
                it.copy(procesando = false, usuario = repository.sesionActual(),
                    mensaje = error, erroresRegistro = erroresTelefono)
            }
            if (error == null) {
                actualizarCuentasAdmin()
                onCreada()
            }
        }
    }

    fun perfilActual() = repository.perfilActual()

    fun actualizarUbicacion(region: String, comuna: String, onResultado: (String?) -> Unit) {
        viewModelScope.launch {
            val error = withContext(Dispatchers.IO) { repository.actualizarUbicacion(region, comuna) }
            onResultado(error)
        }
    }


    fun cerrarSesion() {
        if (_estado.value.procesando) return
        repository.cerrarSesion()
        _estado.value = AuthUiState(cuentaRapida = repository.cuentaRapida())
        _administracion.value = AdministracionUiState()
    }

    override fun onCleared() {
        operacionBiometrica?.let(repository::cancelarBiometria)
        super.onCleared()
    }
}

class AuthViewModelFactory(private val repository: AuthRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(AuthViewModel::class.java))
        return AuthViewModel(repository) as T
    }
}
