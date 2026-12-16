package cl.duoc.cmqsalud.data

import cl.duoc.cmqsalud.data.remote.AccesoEquipo
import cl.duoc.cmqsalud.data.remote.modeloDispositivo
import cl.duoc.cmqsalud.model.LecturaAvisos
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.SystemClock
import cl.duoc.cmqsalud.data.remote.CuentaParaEquipo
import cl.duoc.cmqsalud.data.remote.CuentasParaEquipo
import cl.duoc.cmqsalud.data.remote.EquipoApiService
import cl.duoc.cmqsalud.data.remote.IngresoEquipo
import cl.duoc.cmqsalud.data.remote.VinculoEquipo
import cl.duoc.cmqsalud.model.MiembroEquipo
import cl.duoc.cmqsalud.model.ContrasenaRegistro
import javax.crypto.Cipher
import android.util.Patterns
import cl.duoc.cmqsalud.model.ValidacionRut
import cl.duoc.cmqsalud.model.RegionesComunasChile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import cl.duoc.cmqsalud.model.NumeroTelefonoRegistro
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class RolDemo(val etiqueta: String) {
    ADMINISTRADOR("Administrador del sistema"),
    FUNCIONARIO("Funcionario"),
    JEFATURA("Jefatura"),
    ADMINISTRATIVO("Administrativo"),
    RECURSOS_HUMANOS("Recursos Humanos")
}

enum class ContratoDemo(val etiqueta: String) {
    PLAZO_FIJO("Plazo fijo"),
    INDEFINIDO("Indefinido")
}

data class UsuarioDemo(
    val nombre: String, val correo: String, val rol: RolDemo,
    val id: String, val unidad: String, val accesoSensible: Boolean, val cargo: String = "",
    val origenEquipo: String? = null
) {
    val administraDispositivo get() = origenEquipo == null && rol == RolDemo.ADMINISTRADOR
}

data class DatosRegistroUsuario(
    val nombres: String, val apellidoPaterno: String, val apellidoMaterno: String,
    val rut: String, val correo: String, val celular: String, val fijo: String,
    val region: String, val comuna: String,
    val rol: RolDemo = RolDemo.FUNCIONARIO, val unidad: String = "",
    val contrato: ContratoDemo = ContratoDemo.INDEFINIDO, val accesoSensible: Boolean = false,
    val cargo: String = ""
)


data class PerfilUsuarioDemo(
    val nombre: String, val apellidos: String, val rut: String, val correo: String,
    val celular: String, val fijo: String, val region: String,
    val comuna: String, val rol: RolDemo, val cargo: String
)
data class CuentaAdministrable(
    val nombre: String, val correo: String, val rol: RolDemo, val habilitada: Boolean,
    val datos: DatosOficialesCuenta, val celular: String = "",
    val unidad: String = "", val contrato: ContratoDemo = ContratoDemo.INDEFINIDO,
    val accesoSensible: Boolean = false, val cargo: String = ""
)
data class CuentaRapida(val id: String, val nombre: String)
data class EventoAdmin(val fecha: Long, val descripcion: String)

data class DatosOficialesCuenta(
    val nombres: String, val apellidoPaterno: String, val apellidoMaterno: String,
    val rut: String, val region: String, val comuna: String
)

/**
 * Sólo para el MVP académico, sin datos personales ni permisos institucionales.
 * Los roles son locales y NO constituyen autorización segura de producción.
 */
class AuthRepository(context: Context) {
    companion object {
        const val ERROR_CELULAR_DUPLICADO = "Este número de celular ya está registrado en otra cuenta."
        const val ERROR_FIJO_DUPLICADO = "Este número de teléfono fijo ya está registrado en otra cuenta."
        private val DOMINIOS_DE_PRUEBA = setOf("example.com", "example.net", "example.org")
    }

    private val preferences = context.applicationContext.getSharedPreferences(
        "cmq_salud_cuentas_demo_v1", Context.MODE_PRIVATE
    )
    private val biometria = AccesoBiometrico(context.applicationContext)
    private val fotos = FotosPerfil(context.applicationContext)
    private val vinculos = VinculosEquipo(context)
    private data class VerificacionEquipo(val cuenta: String, val origen: String, val token: String, val vence: Long)
    private var verificacionEquipo: VerificacionEquipo? = null

    private val _cambios = MutableStateFlow(0L)
    val cambios = _cambios.asStateFlow()

    init {
        depurarCamposDomicilioAnteriores()
        migrarIdentificadores()
    }

    @Synchronized
    fun requiereConfiguracion(): Boolean = cargarCuentas().length() == 0

    private fun refrescar() { _cambios.value += 1L }

    private fun migrarIdentificadores() {
        val cuentas = cargarCuentas()
        val sinIdentificador = elementos(cuentas).filter { it.optString("id").isBlank() }
        if (sinIdentificador.isEmpty()) return
        sinIdentificador.forEach { it.put("id", UUID.randomUUID().toString()) }
        check(preferences.edit().putString("cuentas", cuentas.toString()).commit())
    }

    /** Cambio de modelo de perfil: elimina calles y números ya innecesarios. */
    @Synchronized
    private fun depurarCamposDomicilioAnteriores() {
        if (preferences.getBoolean("campos_ubicacion_v2", false)) return
        val cuentas = cargarCuentas()
        for (i in 0 until cuentas.length()) {
            val cuenta = cuentas.optJSONObject(i) ?: continue
            cuenta.remove("direccion")
            cuenta.remove("numeroDomicilio")
        }
        // Si falla el commit, se vuelve a intentar la próxima vez que abra la app.
        preferences.edit().putString("cuentas", cuentas.toString())
            .putBoolean("campos_ubicacion_v2", true).commit()
    }

    @Synchronized
    fun sesionActual(): UsuarioDemo? =
        cuentaEnSesion()?.takeIf { it.optBoolean("habilitada", true) }?.let(::usuarioDe)

    @Synchronized
    internal fun sesionLocal(): UsuarioDemo? = sesionActual()?.takeIf { it.origenEquipo == null }

    private fun cuentaEnSesion(): JSONObject? {
        val id = preferences.getString("sesion_cuenta_equipo", null)
        return if (id != null) perfilEquipo(id) else preferences.getString("sesion", null)?.let(::obtenerCuenta)
    }

    private fun guardarSesion(cuenta: JSONObject, editor: SharedPreferences.Editor = preferences.edit()): Boolean =
        if (cuenta.has("origenEquipo")) {
            editor.remove("sesion").putString("sesion_cuenta_equipo", cuenta.getString("id")).commit()
        } else {
            editor.remove("sesion_cuenta_equipo").putString("sesion", cuenta.getString("correo")).commit()
        }

    @Synchronized
    fun sesionInicial(): UsuarioDemo? {
        val sesion = sesionActual()
        if (sesion != null && biometria.cuenta() == sesion.id) {
            cerrarSesion()
            return null
        }
        return sesion
    }

    fun biometriaDisponible() = biometria.disponible()

    @Synchronized
    fun cuentaRapida(): CuentaRapida? {
        val cuenta = cuentaPorId(biometria.cuenta() ?: return null) ?: return null
        if (!cuenta.optBoolean("habilitada", true)) return null
        val nombre = cuenta.optString("nombres").ifBlank { cuenta.optString("nombre") }
        return CuentaRapida(cuenta.getString("id"), nombre)
    }

    @Synchronized
    internal fun prepararBiometria(clave: String?, origen: String): AccesoBiometrico.Operacion {
        if (clave == null) {
            val id = checkNotNull(cuentaRapida()?.id)
            val vinculo = perfilEquipo(id)?.optString("origenEquipo")
            require(vinculo == null || (vinculo == origen && vinculos.leer(id, origen) != null)) {
                "Entra con tu cuenta de Equipo para volver a activar el acceso rápido."
            }
            check(sesionActual() == null)
            return biometria.prepararIngreso()
        }
        val sesion = checkNotNull(sesionActual())
        val cuenta = checkNotNull(cuentaPorId(sesion.id))
        require(coincideClave(cuenta, clave)) { "La contraseña no es correcta." }
        return biometria.prepararAlta(sesion.id)
    }

    @Synchronized
    internal fun finalizarBiometria(operacion: AccesoBiometrico.Operacion, cipher: Cipher) {
        val cuenta = checkNotNull(cuentaPorId(operacion.id))
        check(cuenta.optBoolean("habilitada", true))
        val prueba = "${operacion.id}:${cuenta.optLong("revisionAcceso")}".encodeToByteArray()
        if (operacion.alta) {
            check(sesionActual()?.id == operacion.id)
            biometria.activar(operacion, cipher, prueba)
        } else {
            check(sesionActual() == null && biometria.comprobar(operacion, cipher, prueba))
            check(guardarSesion(cuenta))
        }
        refrescar()
    }

    internal fun cancelarBiometria(operacion: AccesoBiometrico.Operacion) = biometria.cancelar(operacion)

    @Synchronized
    fun quitarBiometria() {
        val sesion = sesionActual()
        if (sesion == null || sesion.id == biometria.cuenta()) {
            biometria.quitar()
            refrescar()
        }
    }

    fun fotoActual(id: String) = if (sesionActual()?.id == id) fotos.foto(id) else null

    fun actualizarFoto(id: String, uri: Uri?): String? {
        if (sesionActual()?.id != id) return "Inicia sesión para cambiar tu foto."
        return try {
            if (uri == null) fotos.quitar(id) else fotos.guardar(id, uri)
            registrarCambioFoto()
            null
        } catch (_: Exception) {
            "No se pudo guardar esta imagen. Elige otra foto."
        }
    }

    @Synchronized
    private fun registrarCambioFoto() {
        sesionActual()?.takeIf { it.origenEquipo != null }?.let {
            preferences.edit().putBoolean("foto_equipo_editada_${it.id}", true).apply()
        }
        refrescar()
    }

    internal fun fotoEquipoFueEditada(id: String) = preferences.getBoolean("foto_equipo_editada_$id", false)

    internal fun avatarEquipo(visor: String, integrante: String): String? =
        if (sesionActual()?.id == visor) fotos.miniatura(integrante) else null

    @Synchronized
    internal fun rolesEquipo(visor: String): Map<String, String> =
        if (sesionLocal()?.id == visor) elementos(cargarCuentas()).associate {
            it.getString("id") to rolDe(it).name
        } else emptyMap()

    @Synchronized
    fun directorioLocal(id: String): List<MiembroEquipo> {
        if (sesionLocal()?.id != id) return emptyList()
        return elementos(cargarCuentas()).filter { it.optBoolean("habilitada", true) }.map { cuenta ->
            val usuario = usuarioDe(cuenta)
            MiembroEquipo(usuario.id, usuario.nombre, usuario.cargo, usuario.id == id, usuario.rol.name)
        }.sortedWith(compareByDescending<MiembroEquipo> { it.enLinea }.thenBy { it.nombre.lowercase(Locale.ROOT) })
    }

    @Synchronized
    fun perfilActual(): PerfilUsuarioDemo? {
        val sesion = sesionActual() ?: return null
        val cuenta = cuentaEnSesion() ?: return null
        val apellidos = listOf(cuenta.optString("apellidoPaterno"), cuenta.optString("apellidoMaterno"))
            .filter(String::isNotBlank).joinToString(" ")
        return PerfilUsuarioDemo(
            nombre = cuenta.optString("nombres").ifBlank { cuenta.optString("nombre") },
            apellidos = apellidos, rut = cuenta.optString("rut"),
            correo = sesion.correo, celular = cuenta.optString("celular"),
            fijo = cuenta.optString("fijo"), region = cuenta.optString("region"),
            comuna = cuenta.optString("comuna"), rol = sesion.rol, cargo = sesion.cargo
        )
    }

    /** Devuelve null cuando se completa la operación, o un mensaje si falla. */
    @Synchronized
    fun registrar(datos: DatosRegistroUsuario, clave: String, configurar: Boolean = false): String? {
        val actor = sesionLocal()
        if (configurar && !requiereConfiguracion()) return "La administración inicial ya está configurada."
        if (!configurar && actor?.rol != RolDemo.ADMINISTRADOR) {
            return "Solo un administrador de RR. HH. puede crear cuentas."
        }
        val rol = if (configurar) RolDemo.ADMINISTRADOR else datos.rol
        if (rol.necesitaUnidad() && datos.unidad.isBlank()) return "Indica la unidad asignada."
        if (datos.cargo.trim().length > 80) return "El cargo admite hasta 80 caracteres."
        if (!ContrasenaRegistro.valida(clave)) return ContrasenaRegistro.REQUISITOS
        if (datos.nombres.trim().length < 2 || !ValidacionRut.valido(datos.rut) ||
            !Patterns.EMAIL_ADDRESS.matcher(datos.correo.trim()).matches()
        ) return "Revisa los datos de identificación y acceso."
        val normalized = normalizar(datos.correo)
        val cuentasPrevias = cargarCuentas()
        if (buscarEn(cuentasPrevias, normalized) != null) return "Este correo ya está registrado en el piloto."
        val rutNuevo = datos.rut.uppercase(Locale.ROOT).filter { it.isDigit() || it == 'K' }
        if ((0 until cuentasPrevias.length()).any {
                cuentasPrevias.optJSONObject(it)?.optString("rut")?.let { guardado ->
                    guardado.uppercase(Locale.ROOT).filter { ch -> ch.isDigit() || ch == 'K' } == rutNuevo
                } == true
            }) return "Este RUT ficticio ya fue registrado."

        // Se valida sobre TODAS las cuentas guardadas, incluso las deshabilitadas.
        // No basta con comprobar el campo del formulario: el repositorio también
        // debe rechazar el registro antes de escribir datos o crear una sesión.
        val telefonosRegistrados = (0 until cuentasPrevias.length()).mapNotNull { i ->
            cuentasPrevias.optJSONObject(i)?.let { cuenta ->
                cuenta.optString("celular") to cuenta.optString("fijo")
            }
        }
        when (NumeroTelefonoRegistro.buscarDuplicado(datos.celular, datos.fijo, telefonosRegistrados)) {
            NumeroTelefonoRegistro.Campo.CELULAR -> return ERROR_CELULAR_DUPLICADO
            NumeroTelefonoRegistro.Campo.FIJO -> return ERROR_FIJO_DUPLICADO
            null -> Unit
        }
        return try {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val digest = hash(clave, salt)
            val cuentas = cuentasPrevias
            cuentas.put(JSONObject().apply {
                put("id", UUID.randomUUID().toString())
                put("unidad", datos.unidad.trim())
                put("cargo", datos.cargo.trim())
                put("contrato", datos.contrato.name)
                put("accesoSensible", datos.accesoSensible && rol.admiteDatosSensibles())
                put("nombre", "${datos.nombres.trim()} ${datos.apellidoPaterno.trim()}".trim())
                put("nombres", datos.nombres.trim())
                put("apellidoPaterno", datos.apellidoPaterno.trim())
                put("apellidoMaterno", datos.apellidoMaterno.trim())
                put("rut", rutNuevo)
                put("celular", datos.celular.trim())
                put("fijo", datos.fijo.trim())
                put("region", datos.region.trim())
                put("comuna", datos.comuna.trim())
                put("correo", normalized)
                put("salt", Base64.getEncoder().encodeToString(salt))
                put("claveHash", Base64.getEncoder().encodeToString(digest))
                put("rol", rol.name)
                put("habilitada", true)
            })
            val audit = cargarAuditoria().apply {
                put(JSONObject().put("fecha", System.currentTimeMillis())
                    .put("descripcion", "${actor?.correo ?: "Configuración inicial"} creó $normalized (${rol.etiqueta})"))
            }
            val editor = preferences.edit().putString("cuentas", cuentas.toString())
                .putString("auditoria", audit.toString())
            if (configurar) editor.remove("sesion_cuenta_equipo").putString("sesion", normalized)
            if (editor.commit()) {
                refrescar()
                null
            } else "No se pudieron guardar los datos de acceso."
        } catch (_: Exception) {
            "No se pudo completar el registro. Inténtalo nuevamente."
        }
    }

    @Synchronized
    fun iniciarSesion(correo: String, clave: String): String? {
        val cuenta = obtenerCuenta(normalizar(correo)) ?: return "Correo o contraseña incorrectos."
        return autenticar(cuenta, clave, "Correo o contraseña incorrectos.")
    }

    @Synchronized
    fun iniciarSesionRecordada(id: String, clave: String): String? {
        val cuenta = id.takeIf { it == biometria.cuenta() }?.let(::cuentaPorId)
            ?: return "El acceso rápido se desactivó. Ingresa con tu correo y contraseña."
        if (cuenta.has("origenEquipo")) return "Esta cuenta se conecta desde Iniciar sesión con Equipo."
        return autenticar(cuenta, clave, "La contraseña no es correcta.")
    }

    @Synchronized
    internal fun correoCuentaRapida(id: String): String? =
        id.takeIf { it == biometria.cuenta() }?.let(::cuentaPorId)?.optString("correo")

    private fun autenticar(cuenta: JSONObject, clave: String, errorClave: String): String? {
        if (!cuenta.optBoolean("habilitada", true)) return "Cuenta deshabilitada. Contacta al administrador."
        return try {
            if (!coincideClave(cuenta, clave)) {
                errorClave
            } else if (guardarSesion(cuenta)) {
                refrescar()
                null
            } else {
                "No se pudo guardar la sesión de demostración."
            }
        } catch (_: Exception) {
            "No fue posible acceder. Inténtalo nuevamente."
        }
    }

    private fun coincideClave(cuenta: JSONObject, clave: String): Boolean {
        val salt = Base64.getDecoder().decode(cuenta.getString("salt"))
        val esperado = Base64.getDecoder().decode(cuenta.getString("claveHash"))
        return MessageDigest.isEqual(esperado, hash(clave, salt))
    }

    @Synchronized
    fun cerrarSesion() {
        verificacionEquipo = null
        preferences.edit().remove("sesion").remove("sesion_cuenta_equipo").apply()
        refrescar()
    }

    @Synchronized
    internal fun sesionEquipo(id: String, origen: String): String? = verificacionEquipo?.takeIf {
        it.cuenta == id && it.origen == origen && it.vence > SystemClock.elapsedRealtime() && sesionActual()?.id == id
    }?.token

    @Synchronized
    internal fun olvidarSesionEquipo(id: String, origen: String) {
        if (verificacionEquipo?.let { it.cuenta == id && it.origen == origen } == true) verificacionEquipo = null
    }

    internal suspend fun confirmarCuentaEquipo(
        id: String, origen: String, api: EquipoApiService, clave: String
    ): String {
        val usuario = checkNotNull(sesionActual()?.takeIf { it.id == id })
        comprobarCorreoParaSala(usuario.correo, origen)
        val comprobacion = api.iniciarSesion(IngresoEquipo(usuario.correo, clave))
        val token = checkNotNull(comprobacion.token)
        check(token.isNotBlank() && comprobacion.segundos > 0)
        synchronized(this) {
            check(sesionActual() == usuario)
            verificacionEquipo = VerificacionEquipo(
                id, origen, token, SystemClock.elapsedRealtime() + comprobacion.segundos.coerceAtMost(900) * 1_000
            )
        }
        return token
    }

    internal suspend fun conectarCuentaEquipo(
        id: String, origen: String, api: EquipoApiService, clave: String, invitacion: String? = null
    ): VinculoEquipo {
        val usuario = checkNotNull(sesionActual()?.takeIf { it.id == id })
        check(usuario.origenEquipo == null || usuario.origenEquipo == origen)
        comprobarCorreoParaSala(usuario.correo, origen)
        val foto = withContext(Dispatchers.IO) { avatarEquipo(id, id) }
        val comprobacion = api.iniciarSesion(IngresoEquipo(usuario.correo, clave, conectar = true, foto = foto,
            invitacion = invitacion))
        val vinculo = requireNotNull(comprobacion.vinculo) { "Esta sala todavía requiere invitación." }
        check(vinculo.id.isNotBlank() && vinculo.token.isNotBlank())
        withContext(Dispatchers.IO) {
            synchronized(this@AuthRepository) {
                check(sesionActual() == usuario)
                vinculos.guardar(id, origen, vinculo)
            }
        }
        return vinculo
    }

    internal suspend fun iniciarSesionCuentaPublicada(
        correo: String, origen: String, api: EquipoApiService, clave: String, invitacion: String? = null
    ) {
        val email = normalizar(correo)
        comprobarCorreoParaSala(email, origen)
        val resultado = api.iniciarSesion(IngresoEquipo(email, clave, conectar = true, invitacion = invitacion))
        val cuenta = checkNotNull(resultado.cuenta) { "El servidor debe actualizarse para reconocer tu cuenta en este celular." }
        val vinculo = checkNotNull(resultado.vinculo)
        val miembro = checkNotNull(cuenta.id)
        check(miembro == vinculo.id && UUID.fromString(miembro).toString() == miembro && vinculo.token.isNotBlank())
        val nombre = checkNotNull(cuenta.nombre?.takeIf(String::isNotBlank))
        val rol = checkNotNull(cuenta.rol)
        val id = UUID.nameUUIDFromBytes("equipo/$origen/$miembro".encodeToByteArray()).toString()
        withContext(Dispatchers.IO) {
            // El verificador de este celular se utiliza para el consentimiento biométrico.
            val salt = ByteArray(16).also(SecureRandom()::nextBytes)
            val verificador = hash(clave, salt)
            synchronized(this@AuthRepository) {
                check(sesionActual() == null)
                val perfil = (perfilEquipo(id) ?: JSONObject()).apply {
                    put("id", id)
                    put("correo", email)
                    put("nombre", nombre)
                    put("rol", rol.name)
                    put("unidad", cuenta.unidad.orEmpty())
                    put("cargo", cuenta.cargo.orEmpty())
                    put("origenEquipo", origen)
                    put("salt", Base64.getEncoder().encodeToString(salt))
                    put("claveHash", Base64.getEncoder().encodeToString(verificador))
                }
                vinculos.guardar(id, origen, vinculo)
                val editor = preferences.edit().putString(clavePerfilEquipo(id), perfil.toString())
                if (!guardarSesion(perfil, editor)) {
                    vinculos.borrar(id, origen, vinculo)
                    error("No se pudo guardar el acceso a Equipo.")
                }
                refrescar()
            }
        }
    }

    @Synchronized
    internal fun entrarEnModoLocal(origen: String) {
        val id = sesionActual()?.id ?: return
        vinculos.leer(id, origen)?.let { vinculos.borrar(id, origen, it) }
    }

    @Synchronized
    internal fun cuentasParaEquipo(solicitante: String, soloCuentasFicticias: Boolean = false): CuentasParaEquipo {
        require(esAdministradorActivo(solicitante)) { "Solo el administrador puede publicar cuentas en Equipo." }
        val cuentas = elementos(cargarCuentas()).filter { cuenta ->
            !soloCuentasFicticias || correoFicticio(cuenta.getString("correo"))
        }
        return CuentasParaEquipo(cuentas.map { cuenta ->
            val usuario = usuarioDe(cuenta)
            CuentaParaEquipo(
                usuario.id, usuario.correo, usuario.nombre, usuario.cargo, usuario.rol.name,
                usuario.unidad, usuario.accesoSensible, cuenta.optBoolean("habilitada", true),
                cuenta.getString("salt"), cuenta.getString("claveHash")
            )
        })
    }

    private fun CuentaParaEquipo.huellaPublicacion(): String {
        val datos = JSONArray(listOf(id, correo, nombre, cargo, rol, unidad, accesoSensible, habilitada, salt, claveHash))
        return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(datos.toString().encodeToByteArray()))
    }

    // Se compara contra la instantánea que el servidor confirmó, no contra el estado actual del formulario.
    internal fun confirmarPublicacion(servidor: String, lote: CuentasParaEquipo) {
        val editor = preferences.edit()
        lote.cuentas.forEach { editor.putString("publicada/$servidor/${it.id}", it.huellaPublicacion()) }
        editor.apply()
    }

    @Synchronized
    internal fun publicacionesPendientes(admin: String, servidor: String): Set<String> {
        if (servidor.isBlank() || !esAdministradorActivo(admin)) return emptySet()
        return cuentasParaEquipo(admin, ConfiguracionServidor.esSalaPublicaDePrueba(servidor)).cuentas
            .filter { preferences.getString("publicada/$servidor/${it.id}", null) != it.huellaPublicacion() }
            .mapTo(mutableSetOf()) { it.correo }
    }

    private fun correoFicticio(correo: String): Boolean {
        val usuario = correo.substringBeforeLast('@', "")
        if (usuario.isBlank() || '@' in usuario) return false
        val dominio = correo.substringAfterLast('@', "").lowercase(Locale.ROOT)
        return dominio in DOMINIOS_DE_PRUEBA ||
            dominio.endsWith(".test") || dominio.endsWith(".example") || dominio.endsWith(".invalid")
    }

    private fun comprobarCorreoParaSala(correo: String, origen: String) {
        require(!ConfiguracionServidor.esSalaPublicaDePrueba(origen) || correoFicticio(correo)) {
            "Esta sala pública admite cuentas de prueba. Usa la dirección privada del equipo para entrar con el correo que registraste."
        }
    }

    @Synchronized
    fun listarCuentas(solicitante: String): List<CuentaAdministrable> {
        if (!esAdministradorActivo(solicitante)) return emptyList()
        val cuentas = cargarCuentas()
        return (0 until cuentas.length()).mapNotNull { cuentas.optJSONObject(it) }.map { cuenta ->
            CuentaAdministrable(
                cuenta.optString("nombre"), cuenta.optString("correo"),
                rolDe(cuenta), cuenta.optBoolean("habilitada", true),
                datosOficiales(cuenta), cuenta.optString("celular"),
                cuenta.optString("unidad"), contratoDe(cuenta), cuenta.optBoolean("accesoSensible"),
                cuenta.optString("cargo")
            )
        }
    }

    @Synchronized
    fun listarAuditoria(solicitante: String): List<EventoAdmin> {
        if (!esAdministradorActivo(solicitante)) return emptyList()
        val eventos = cargarAuditoria()
        return (0 until eventos.length()).mapNotNull { eventos.optJSONObject(it) }
            .map { EventoAdmin(it.optLong("fecha"), it.optString("descripcion")) }
            .asReversed().take(15)
    }

    @Synchronized
    fun cambiarEstado(solicitante: String, objetivo: String, habilitar: Boolean): String? {
        val error = validarGestion(solicitante, objetivo)
        if (error != null) return error
        val cuentas = cargarCuentas()
        val cuenta = buscarEn(cuentas, objetivo) ?: return "La cuenta ya no existe."
        if (!habilitar && rolDe(cuenta) == RolDemo.ADMINISTRADOR && numeroAdministradores(cuentas) <= 1) {
            return "No puedes deshabilitar al último administrador."
        }
        cuenta.put("habilitada", habilitar)
        if (!habilitar) cuenta.put("revisionAcceso", cuenta.optLong("revisionAcceso") + 1)
        if (!registrarCambio(cuentas, "${solicitante}: ${if (habilitar) "reactivó" else "deshabilitó"} ${normalizar(objetivo)}")) {
            return "No se pudo actualizar la cuenta."
        }
        if (!habilitar && biometria.cuenta() == cuenta.optString("id")) biometria.quitar()
        return null
    }

    @Synchronized
    fun cambiarPermisos(
        solicitante: String, objetivo: String, rol: RolDemo,
        unidad: String, contrato: ContratoDemo, accesoSensible: Boolean, cargo: String? = null
    ): String? {
        validarGestion(solicitante, objetivo)?.let { return it }
        if (rol.necesitaUnidad() && unidad.isBlank()) return "Indica la unidad asignada."
        if (cargo != null && cargo.trim().length > 80) return "El cargo admite hasta 80 caracteres."
        val cuentas = cargarCuentas()
        val cuenta = buscarEn(cuentas, objetivo) ?: return "La cuenta ya no existe."
        if (rolDe(cuenta) == RolDemo.ADMINISTRADOR && cuenta.optBoolean("habilitada", true) &&
            rol != RolDemo.ADMINISTRADOR && numeroAdministradores(cuentas) <= 1
        ) return "Debe quedar al menos un administrador activo."
        val permiso = accesoSensible && rol.admiteDatosSensibles()
        val cargoAnterior = cuenta.optString("cargo")
        val cargoNuevo = cargo?.trim() ?: cargoAnterior
        val anterior = "${rolDe(cuenta).etiqueta}, ${cuenta.optString("unidad")}, ${contratoDe(cuenta).etiqueta}, " +
            "sensibles: ${cuenta.optBoolean("accesoSensible")}, cargo: ${cargoAnterior.ifBlank { "sin indicar" }}"
        cuenta.put("rol", rol.name).put("unidad", unidad.trim()).put("contrato", contrato.name)
            .put("accesoSensible", permiso).put("cargo", cargoNuevo)
        val nuevo = "${rol.etiqueta}, ${unidad.trim()}, ${contrato.etiqueta}, sensibles: $permiso, " +
            "cargo: ${cargoNuevo.ifBlank { "sin indicar" }}"
        return if (registrarCambio(cuentas, "$solicitante actualizó permisos de $objetivo ($anterior → $nuevo)")) null
        else "No se pudieron actualizar los permisos."
    }

    @Synchronized
    fun buscarTitular(id: String?): UsuarioDemo? = id?.let { identificador ->
        elementos(cargarCuentas()).firstOrNull { it.optString("id") == identificador }?.let(::usuarioDe)
    }

    @Synchronized
    fun titularesDisponibles(): List<UsuarioDemo> = elementos(cargarCuentas())
        .filter { it.optBoolean("habilitada", true) && rolDe(it) != RolDemo.ADMINISTRADOR }
        .map(::usuarioDe).sortedBy { it.nombre }

    private fun validarGestion(solicitante: String, objetivo: String): String? = when {
        !esAdministradorActivo(solicitante) -> "Acceso denegado: se requiere rol administrador."
        normalizar(solicitante) == normalizar(objetivo) -> "No puedes modificar tu propia cuenta desde este panel."
        else -> null
    }

    private fun esAdministradorActivo(correo: String): Boolean {
        val actual = sesionLocal() ?: return false
        return actual.correo == normalizar(correo) && actual.administraDispositivo
    }

    private fun numeroAdministradores(cuentas: JSONArray): Int =
        elementos(cuentas).count { rolDe(it) == RolDemo.ADMINISTRADOR && it.optBoolean("habilitada", true) }

    private fun registrarCambio(cuentas: JSONArray, descripcion: String): Boolean {
        val eventos = cargarAuditoria()
        eventos.put(JSONObject().put("fecha", System.currentTimeMillis()).put("descripcion", descripcion))
        val editor = preferences.edit().putString("cuentas", cuentas.toString())
            .putString("auditoria", eventos.toString())
        if (!editor.commit()) return false
        refrescar()
        return true
    }

    @Synchronized
    fun cambiarCorreo(solicitante: String, objetivo: String, correoNuevo: String): String? {
        validarGestion(solicitante, objetivo)?.let { return it }
        val email = normalizar(correoNuevo)
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) return "Ingresa un correo válido."
        val cuentas = cargarCuentas()
        val cuenta = buscarEn(cuentas, objetivo) ?: return "La cuenta ya no existe."
        val anterior = cuenta.getString("correo")
        if (anterior == email) return null
        if (buscarEn(cuentas, email) != null) return "Ese correo ya se encuentra registrado."
        cuenta.put("correo", email)
        return if (registrarCambio(cuentas, "$solicitante cambió el correo de $anterior a $email")) null
        else "No se pudo guardar el correo."
    }

    @Synchronized
    fun actualizarDatosOficiales(solicitante: String, objetivo: String, datos: DatosOficialesCuenta): String? {
        if (!esAdministradorActivo(solicitante)) return "Acceso denegado: se requiere rol administrador."
        val cuentas = cargarCuentas()
        val cuenta = buscarEn(cuentas, objetivo) ?: return "La cuenta ya no existe."
        val anterior = datosOficiales(cuenta)
        val nombres = datos.nombres.trim()
        val paterno = datos.apellidoPaterno.trim()
        val materno = datos.apellidoMaterno.trim()
        val rut = ValidacionRut.normalizado(datos.rut)
        val cambioNombre = nombres != anterior.nombres || paterno != anterior.apellidoPaterno ||
            materno != anterior.apellidoMaterno
        val cambioRut = rut != ValidacionRut.normalizado(anterior.rut)
        val cambioUbicacion = datos.region != anterior.region || datos.comuna != anterior.comuna

        if (cambioNombre && nombres.length < 2) return "Ingresa el nombre de la persona."
        if (cambioRut) {
            if (!ValidacionRut.valido(datos.rut)) return "Revisa el RUT ficticio."
            if (elementos(cuentas).any {
                it.optString("id") != cuenta.optString("id") && ValidacionRut.normalizado(it.optString("rut")) == rut
            }) return "El RUT ficticio ya está registrado en otra cuenta."
        }
        if (cambioUbicacion && !RegionesComunasChile.comunaValida(datos.region, datos.comuna)) {
            return "Selecciona una región y una comuna que correspondan."
        }
        if (!cambioNombre && !cambioRut && !cambioUbicacion) return null

        if (cambioNombre) {
            cuenta.put("nombre", "$nombres $paterno".trim()).put("nombres", nombres)
                .put("apellidoPaterno", paterno).put("apellidoMaterno", materno)
        }
        if (cambioRut) cuenta.put("rut", rut)
        if (cambioUbicacion) cuenta.put("region", datos.region).put("comuna", datos.comuna)
        val campos = buildList {
            if (cambioNombre) add("nombre y apellidos")
            if (cambioRut) add("RUT")
            if (cambioUbicacion) add("región y comuna")
        }
        return if (registrarCambio(cuentas, "$solicitante actualizó ${campos.joinToString()} de $objetivo")) null
        else "No se pudieron guardar los datos de la cuenta."
    }

    private fun datosOficiales(cuenta: JSONObject) = DatosOficialesCuenta(
        cuenta.optString("nombres").ifBlank { cuenta.optString("nombre") },
        cuenta.optString("apellidoPaterno"), cuenta.optString("apellidoMaterno"),
        cuenta.optString("rut"), cuenta.optString("region"), cuenta.optString("comuna")
    )

    @Synchronized
    fun actualizarContacto(celular: String, fijo: String): String? {
        val usuario = sesionActual() ?: return "Inicia sesión."
        val movil = celular.trim()
        val telefono = fijo.trim()
        if (!Regex("[+]569[0-9]{8}").matches(movil)) return "Usa +569 seguido de 8 dígitos."
        if (telefono.isNotBlank() && !Regex("[+]56[0-9]{8,10}").matches(telefono)) return "Revisa el teléfono fijo."
        if (usuario.origenEquipo != null) {
            val perfil = perfilEquipo(usuario.id) ?: return "Cuenta no encontrada."
            perfil.put("celular", movil).put("fijo", telefono)
            return if (preferences.edit().putString(clavePerfilEquipo(usuario.id), perfil.toString()).commit()) {
                refrescar()
                null
            } else "No se pudo guardar el contacto."
        }
        val cuentas = cargarCuentas()
        val cuenta = buscarEn(cuentas, usuario.correo) ?: return "Cuenta no encontrada."
        val otras = elementos(cuentas).filter { it.optString("id") != usuario.id }
        when (NumeroTelefonoRegistro.buscarDuplicado(movil, telefono, otras.map {
            it.optString("celular") to it.optString("fijo")
        })) {
            NumeroTelefonoRegistro.Campo.CELULAR -> return ERROR_CELULAR_DUPLICADO
            NumeroTelefonoRegistro.Campo.FIJO -> return ERROR_FIJO_DUPLICADO
            null -> Unit
        }
        val campos = buildList {
            if (cuenta.optString("celular") != movil) add("celular")
            if (cuenta.optString("fijo") != telefono) add("teléfono fijo")
        }
        if (campos.isEmpty()) return null
        cuenta.put("celular", movil).put("fijo", telefono)
        return if (registrarCambio(cuentas, "${usuario.correo} actualizó ${campos.joinToString()}")) null
        else "No se pudo guardar el contacto."
    }

    @Synchronized
    fun lecturaAvisos(): LecturaAvisos = sesionActual()?.let {
        LecturaAvisos(preferences.getLong("avisos_vistos_${it.id}", 0L),
            preferences.getStringSet("avisos_individuales_${it.id}", null).orEmpty())
    } ?: LecturaAvisos()

    @Synchronized
    fun marcarAvisoVisto(cuenta: String, identidad: String) {
        if (sesionActual()?.id != cuenta) return
        val clave = "avisos_individuales_$cuenta"
        val previos = preferences.getStringSet(clave, null).orEmpty()
        if (identidad in previos) return
        preferences.edit().putStringSet(clave, previos + identidad).apply()
        refrescar()
    }

    @Synchronized
    internal fun anotarIngreso(metodo: String) {
        val usuario = sesionActual() ?: return
        val clave = "ingresos_${usuario.id}"
        val accesos = JSONArray().put(JSONObject().put("fecha", System.currentTimeMillis())
            .put("dispositivo", "${modeloDispositivo()} · $metodo"))
        historialLocal().take(19).forEach {
            accesos.put(JSONObject().put("fecha", it.fecha).put("dispositivo", it.dispositivo))
        }
        preferences.edit().putString(clave, accesos.toString()).apply()
    }

    @Synchronized
    internal fun historialLocal(): List<AccesoEquipo> {
        val usuario = sesionActual() ?: return emptyList()
        val registros = runCatching { JSONArray(preferences.getString("ingresos_${usuario.id}", "[]")) }
            .getOrNull() ?: return emptyList()
        return elementos(registros).map { AccesoEquipo(it.optLong("fecha"), it.optString("dispositivo")) }
    }

    internal suspend fun historialEquipo(id: String, origen: String, api: EquipoApiService): List<AccesoEquipo> {
        val vinculo = withContext(Dispatchers.IO) { vinculos.leer(id, origen) } ?: return emptyList()
        check(sesionActual()?.id == id)
        val accesos = api.historial("Bearer ${vinculo.token}")
        check(sesionActual()?.id == id)
        return accesos
    }

    private fun cargarAuditoria(): JSONArray = try {
        JSONArray(preferences.getString("auditoria", "[]") ?: "[]")
    } catch (_: Exception) { JSONArray() }

    private fun normalizar(correo: String) = correo.trim().lowercase(Locale.ROOT)
    private fun cargarCuentas(): JSONArray = try {
        JSONArray(preferences.getString("cuentas", "[]") ?: "[]")
    } catch (_: Exception) { JSONArray() }

    private fun obtenerCuenta(correo: String): JSONObject? = buscarEn(cargarCuentas(), correo)

    private fun cuentaPorId(id: String): JSONObject? =
        elementos(cargarCuentas()).firstOrNull { it.optString("id") == id } ?: perfilEquipo(id)

    private fun clavePerfilEquipo(id: String) = "perfil_equipo_$id"

    private fun perfilEquipo(id: String): JSONObject? =
        preferences.getString(clavePerfilEquipo(id), null)?.let { runCatching { JSONObject(it) }.getOrNull() }
    private fun buscarEn(cuentas: JSONArray, correo: String): JSONObject? {
        for (i in 0 until cuentas.length()) {
            val cuenta = cuentas.optJSONObject(i) ?: continue
            if (cuenta.optString("correo") == normalizar(correo)) return cuenta
        }
        return null
    }

    private fun usuarioDe(cuenta: JSONObject) = UsuarioDemo(
        cuenta.optString("nombre"), cuenta.optString("correo"), rolDe(cuenta),
        cuenta.optString("id"), cuenta.optString("unidad"), cuenta.optBoolean("accesoSensible"),
        cuenta.optString("cargo"), cuenta.optString("origenEquipo").takeIf(String::isNotBlank)
    )

    private fun rolDe(cuenta: JSONObject?): RolDemo =
        RolDemo.entries.firstOrNull { it.name == cuenta?.optString("rol") } ?: RolDemo.FUNCIONARIO

    private fun contratoDe(cuenta: JSONObject): ContratoDemo =
        ContratoDemo.entries.firstOrNull { it.name == cuenta.optString("contrato") } ?: ContratoDemo.INDEFINIDO

    private fun elementos(array: JSONArray): List<JSONObject> =
        (0 until array.length()).mapNotNull { array.optJSONObject(it) }

    private fun hash(clave: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(clave.toCharArray(), salt, 120_000, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
    }
}

fun RolDemo.necesitaUnidad() = this in setOf(RolDemo.FUNCIONARIO, RolDemo.JEFATURA, RolDemo.ADMINISTRATIVO)

fun RolDemo.admiteDatosSensibles() = this in setOf(RolDemo.RECURSOS_HUMANOS, RolDemo.ADMINISTRATIVO)
