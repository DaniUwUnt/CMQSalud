package cl.duoc.cmqsalud.viewmodel

import cl.duoc.cmqsalud.data.errorInvitacion
import android.util.Patterns
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cl.duoc.cmqsalud.data.AuthRepository
import cl.duoc.cmqsalud.data.AccesoBiometrico
import cl.duoc.cmqsalud.data.CuentaRapida
import cl.duoc.cmqsalud.data.ConfiguracionServidor
import cl.duoc.cmqsalud.data.DatosRegistroUsuario
import cl.duoc.cmqsalud.model.ValidacionRut
import cl.duoc.cmqsalud.model.ContrasenaRegistro
import cl.duoc.cmqsalud.model.RegionesComunasChile
import cl.duoc.cmqsalud.data.CuentaAdministrable
import cl.duoc.cmqsalud.data.DatosOficialesCuenta
import cl.duoc.cmqsalud.data.EventoAdmin
import cl.duoc.cmqsalud.data.RolDemo
import cl.duoc.cmqsalud.data.ContratoDemo
import cl.duoc.cmqsalud.data.necesitaUnidad
import cl.duoc.cmqsalud.data.UsuarioDemo
import cl.duoc.cmqsalud.data.remote.RetrofitCatalogo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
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
    val pendientes: Set<String> = emptySet(),
    val procesando: Boolean = false,
    val mensaje: String? = null
)

enum class AccionAdmin { DESHABILITAR, REACTIVAR }

class AuthViewModel(
    internal val repository: AuthRepository,
    internal val configuracion: ConfiguracionServidor
) : ViewModel() {
    val servidorEquipo = configuracion.seleccion
    private val _estado = MutableStateFlow(AuthUiState(
        usuario = repository.sesionInicial()?.takeIf { usuario ->
            val origenCorrecto = usuario.origenEquipo == null || usuario.origenEquipo == servidorEquipo.value.url
            if (!origenCorrecto) repository.cerrarSesion()
            origenCorrecto
        }, cuentaRapida = repository.cuentaRapida()
    ))
    val estado: StateFlow<AuthUiState> = _estado.asStateFlow()
    private var operacionBiometrica: AccesoBiometrico.Operacion? = null

    private val _administracion = MutableStateFlow(AdministracionUiState())
    val administracion: StateFlow<AdministracionUiState> = _administracion.asStateFlow()

    fun actualizarCuentasAdmin() {
        val admin = _estado.value.usuario
        if (admin?.administraDispositivo != true) {
            _administracion.value = AdministracionUiState(mensaje = "Acceso denegado.")
            return
        }
        _administracion.update {
            it.copy(
                cuentas = repository.listarCuentas(admin.correo),
                pendientes = repository.publicacionesPendientes(admin.correo, servidorEquipo.value.url),
                auditoria = repository.listarAuditoria(admin.correo)
            )
        }
    }

    fun ejecutarAccionAdmin(correo: String, accion: AccionAdmin) {
        if (_administracion.value.procesando) return
        val administrador = _estado.value.usuario
        if (administrador?.administraDispositivo != true) {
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
                    pendientes = repository.publicacionesPendientes(administrador.correo, servidorEquipo.value.url),
                    mensaje = error ?: "Cambio guardado en este celular. Para aplicarlo al grupo, publica las cuentas.",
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

    fun iniciarSesion(correo: String, clave: String, conEquipo: Boolean = false) {
        val correoErr = if (!Patterns.EMAIL_ADDRESS.matcher(correo.trim()).matches())
            "Ingresa un correo electrónico válido." else null
        iniciar(correo, correoErr, clave, conEquipo) { repository.iniciarSesion(correo, clave) }
    }

    fun iniciarSesionRecordada(clave: String, conEquipo: Boolean = false) {
        val id = _estado.value.cuentaRapida?.id ?: return
        iniciar(repository.correoCuentaRapida(id), null, clave, conEquipo) {
            repository.iniciarSesionRecordada(id, clave)
        }
    }

    private fun iniciar(correo: String?, correoErr: String?, clave: String, conEquipo: Boolean, autenticar: () -> String?) {
        if (_estado.value.procesando) return
        val claveErr = if (clave.isBlank()) "La contraseña es obligatoria." else null
        _estado.update {
            it.copy(correoError = correoErr, claveError = claveErr, mensaje = null)
        }
        if (correoErr != null || claveErr != null) return

        _estado.update { it.copy(procesando = true) }
        viewModelScope.launch {
            val errorLocal = withContext(Dispatchers.Default) { autenticar() }
            val servidor = servidorEquipo.value
            if (errorLocal == null && !conEquipo && servidor.ingresoConEquipo) {
                withContext(Dispatchers.IO) { repository.entrarEnModoLocal(servidor.url) }
            }
            val error = when {
                !conEquipo -> errorLocal
                errorLocal == null -> verificarIngresoEnEquipo(clave)
                correo != null -> verificarIngresoEnEquipo(clave, correo)
                else -> errorLocal
            }
            if (error == null) repository.anotarIngreso(if (conEquipo) "Equipo" else "Local")
            _estado.update {
                it.copy(procesando = false, usuario = if (error == null) repository.sesionActual() else null,
                    mensaje = error, cuentaRapida = repository.cuentaRapida())
            }
        }
    }

    private suspend fun verificarIngresoEnEquipo(clave: String, correoPublicado: String? = null): String? {
        val servidor = servidorEquipo.value.url
        return try {
            require(servidor.isNotBlank()) { "Configura la dirección del servidor desde Equipo." }
            val api = RetrofitCatalogo.crearEquipo(servidor, configuracion)
            val invitacion = withContext(Dispatchers.IO) { configuracion.paseSala(servidor)?.invitacion }
            if (correoPublicado != null) {
                repository.iniciarSesionCuentaPublicada(correoPublicado, servidor, api, clave, invitacion)
            } else {
                val id = checkNotNull(repository.sesionActual()).id
                try {
                    repository.conectarCuentaEquipo(id, servidor, api, clave, invitacion)
                } catch (error: HttpException) {
                    if (error.code() != 403 || configuracion.ingresoConEquipo(servidor)) throw error
                    repository.confirmarCuentaEquipo(id, servidor, api, clave)
                }
            }
            null
        } catch (error: CancellationException) {
            repository.cerrarSesion()
            throw error
        } catch (error: Exception) {
            repository.cerrarSesion()
            when ((error as? HttpException)?.code()) {
                401 -> "Revisa tu correo y contraseña o pide al administrador verificar tu cuenta en Equipo."
                403 -> (error as HttpException).errorInvitacion() ?: if (configuracion.requierePase(servidor)) {
                    "Verifica que la invitación corresponda a esta cuenta y siga vigente."
                } else "La sala todavía requiere una invitación. Pide al administrador revisar su configuración."
                404 -> "El servidor configurado todavía no admite el ingreso con Equipo."
                429 -> "Espera un minuto antes de volver a intentar."
                502, 503, 530 -> "La sala de Equipo no responde. Pide al administrador verificar el servidor y su enlace."
                else -> when (error) {
                    is IOException -> "No se pudo conectar con Equipo. Revisa que el servidor esté activo."
                    is IllegalArgumentException, is IllegalStateException ->
                        error.message ?: "No se pudo confirmar tu cuenta con Equipo."
                    else -> "No se pudo confirmar tu cuenta con el servidor de Equipo."
                }
            }
        }
    }

    fun publicarCuentasEnEquipo(codigo: String, alPublicar: () -> Unit) {
        if (_administracion.value.procesando) return
        val cuenta = _estado.value.usuario?.takeIf { it.administraDispositivo } ?: return
        val servidor = servidorEquipo.value.url
        if (servidor.isBlank() || codigo.isBlank()) return
        _administracion.update { it.copy(procesando = true, mensaje = null) }
        viewModelScope.launch {
            val mensaje = try {
                val cuentas = withContext(Dispatchers.IO) {
                    repository.cuentasParaEquipo(
                        cuenta.correo,
                        soloCuentasFicticias = ConfiguracionServidor.esSalaPublicaDePrueba(servidor)
                    )
                }
                if (cuentas.cuentas.isEmpty()) {
                    "Esta sala pública admite cuentas de prueba. Configura la dirección HTTPS privada del equipo para publicar las cuentas que registraste."
                } else {
                    val servicio = RetrofitCatalogo.crearEquipo(servidor, configuracion)
                    val total = servicio.publicarCuentas("Bearer ${codigo.trim()}", cuentas).total
                    check(total == cuentas.cuentas.size)
                    repository.confirmarPublicacion(servidor, cuentas)
                    actualizarCuentasAdmin()
                    alPublicar()
                    "Cuentas y permisos publicados en Equipo ($total)."
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                when ((error as? HttpException)?.code()) {
                    400, 413 -> "Revisa los datos de las cuentas. La sala admite hasta 100 cuentas del piloto."
                    403 -> "El código privado de administración no corresponde a esta sala."
                    404 -> "El servidor configurado todavía no admite publicar cuentas."
                    409 -> "Un correo de este dispositivo ya pertenece a otra cuenta de la sala."
                    422 -> "La sala pública admite correos de prueba, como usuario@cmq.test."
                    502, 503, 530 -> "La sala de Equipo no responde. Verifica que el servidor y su enlace estén activos."
                    else -> if (error is IOException) "El servidor de Equipo no responde. Revisa la dirección antes de publicar."
                    else "No se pudieron actualizar las cuentas en Equipo."
                }
            }
            _administracion.update { it.copy(procesando = false, mensaje = mensaje) }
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
                runCatching { repository.prepararBiometria(clave, servidorEquipo.value.url) }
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
            if (completa && !operacion.alta) repository.anotarIngreso("Biometría")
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
    val lecturaAvisos = repository.cambios.map { repository.lecturaAvisos() }
    fun marcarAvisoVisto(cuenta: String, identidad: String) = repository.marcarAvisoVisto(cuenta, identidad)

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

    fun actualizarDatosOficiales(correo: String, datos: DatosOficialesCuenta, onResultado: (String?) -> Unit) =
        operar(onResultado) {
            val responsable = repository.sesionActual() ?: error("Inicia sesión.")
            repository.actualizarDatosOficiales(responsable.correo, correo, datos)
        }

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
            if (error == null && _estado.value.usuario?.administraDispositivo == true) actualizarCuentasAdmin()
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
                if (configurar) repository.anotarIngreso("Configuración inicial")
                actualizarCuentasAdmin()
                onCreada()
            }
        }
    }

    fun perfilActual() = repository.perfilActual()

    internal fun historialLocal() = repository.historialLocal()

    internal suspend fun historialEquipo() = withContext(Dispatchers.IO) {
        val usuario = checkNotNull(estado.value.usuario)
        val servidor = servidorEquipo.value.url
        repository.historialEquipo(usuario.id, servidor, RetrofitCatalogo.crearEquipo(servidor, configuracion))
    }

    fun comprobarServidorDeSesion() {
        val origen = estado.value.usuario?.origenEquipo
        if (origen != null && origen != servidorEquipo.value.url) cerrarSesion()
        limpiarErrores()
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

class AuthViewModelFactory(
    private val repository: AuthRepository,
    private val configuracion: ConfiguracionServidor
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(AuthViewModel::class.java))
        return AuthViewModel(repository, configuracion) as T
    }
}
