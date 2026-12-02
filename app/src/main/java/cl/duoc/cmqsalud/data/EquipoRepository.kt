package cl.duoc.cmqsalud.data

import android.content.Context
import cl.duoc.cmqsalud.data.remote.EnvioEquipo
import cl.duoc.cmqsalud.data.remote.EquipoApiService
import cl.duoc.cmqsalud.data.remote.GrupoEquipo
import cl.duoc.cmqsalud.data.remote.InvitacionEquipo
import cl.duoc.cmqsalud.data.remote.PerfilEquipoRemoto
import cl.duoc.cmqsalud.data.remote.PresenciaEquipo
import cl.duoc.cmqsalud.data.remote.VinculoEquipo
import cl.duoc.cmqsalud.model.MensajeEquipo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import retrofit2.HttpException

internal const val INTERVALO_CHAT_MS = 2_000L

class EquipoRepository(
    context: Context,
    private val auth: AuthRepository,
    private val dao: EquipoDao,
    private val api: EquipoApiService?,
    private val baseUrl: String,
    private val configuracion: ConfiguracionServidor? = null
) {
    private val vinculos = VinculosEquipo(context)
    val servicioConfigurado = api != null
    val accesoDirecto = ConfiguracionServidor.accesoDirecto(baseUrl) ||
        configuracion?.requierePase(baseUrl) == true || auth.sesionActual()?.origenEquipo == baseUrl

    private var perfilEnCache: Triple<String, Long, PerfilEquipoRemoto>? = null

    fun grupoLocal(id: String) = auth.cambios.map {
        auth.directorioLocal(id).map { it.copy(foto = auth.avatarEquipo(id, it.id)) } to auth.rolesEquipo(id)
    }.combine(dao.observar()) { (miembros, roles), mensajes ->
        val historial = if (miembros.isEmpty()) emptyList() else mensajes.map { mensaje ->
            if (mensaje.rolAutor != null) mensaje else mensaje.copy(rolAutor = roles[mensaje.autorId])
        }
        GrupoEquipo(miembros, historial)
    }.flowOn(Dispatchers.IO)

    fun leerVinculo(id: String): VinculoEquipo? {
        val usuario = auth.sesionActual() ?: return null
        if (api == null || usuario.id != id || (usuario.origenEquipo != null && usuario.origenEquipo != baseUrl)) return null
        return vinculos.leer(id, baseUrl)
    }

    fun nombreDeCuenta(id: String): String = auth.sesionActual()?.takeIf { it.id == id }?.nombre.orEmpty()

    fun requiereConfirmacion(id: String): Boolean = auth.sesionEquipo(id, baseUrl) == null

    suspend fun conectar(id: String, clave: String): VinculoEquipo {
        require(clave.isNotBlank()) { "Confirma la contraseña de tu cuenta." }
        val invitacion = withContext(Dispatchers.IO) { configuracion?.paseSala(baseUrl)?.invitacion }
        return auth.conectarCuentaEquipo(id, baseUrl, requireNotNull(api), clave, invitacion)
    }

    suspend fun unirse(id: String, codigo: String, clave: String): VinculoEquipo {
        val servicio = requireNotNull(api)
        val perfil = perfilCompartido(id)
        require(codigo.isNotBlank()) { "Escribe el código de invitación." }
        val token = auth.sesionEquipo(id, baseUrl) ?: run {
            require(clave.isNotBlank()) { "Confirma la contraseña de tu cuenta." }
            auth.confirmarCuentaEquipo(id, baseUrl, servicio, clave)
        }
        val vinculo = try {
            servicio.unirse("Bearer ${token}", InvitacionEquipo(codigo.trim(), perfil.foto))
        } catch (error: HttpException) {
            if (error.code() == 401) auth.olvidarSesionEquipo(id, baseUrl)
            throw error
        }
        withContext(Dispatchers.IO) {
            usuarioActivo(id)
            vinculos.guardar(id, baseUrl, vinculo)
        }
        return vinculo
    }

    suspend fun consultar(id: String, vinculo: VinculoEquipo) =
        requireNotNull(api).consultar(autorizar(id, vinculo))

    suspend fun presencia(id: String, vinculo: VinculoEquipo, previo: PerfilEquipoRemoto?, escribiendo: Boolean): PerfilEquipoRemoto {
        val usuario = usuarioActivo(id)
        val perfil = perfilCompartido(id)
        val publicarPerfil = perfil != previo &&
            (usuario.origenEquipo == null || perfil.foto != null || auth.fotoEquipoFueEditada(id))
        requireNotNull(api).presencia(autorizar(id, vinculo), PresenciaEquipo(true, perfil.takeIf { publicarPerfil }, escribiendo))
        return perfil
    }

    private suspend fun perfilCompartido(id: String): PerfilEquipoRemoto {
        val usuario = usuarioActivo(id)
        val version = auth.cambios.value
        perfilEnCache?.let { (cuenta, cambio, perfil) -> if (cuenta == id && cambio == version) return perfil }
        val avatar = withContext(Dispatchers.IO) { auth.avatarEquipo(id, id) }
        // Los servidores anteriores esperan estos datos en presencia. El directorio actual toma el rol de la cuenta.
        return PerfilEquipoRemoto(usuario.cargo, usuario.rol.name, avatar).also {
            perfilEnCache = Triple(id, version, it)
        }
    }

    // La señal de salida también se intenta cuando la app recién cerró la sesión local.
    suspend fun desconectar(vinculo: VinculoEquipo) =
        requireNotNull(api).presencia("Bearer ${vinculo.token}", PresenciaEquipo(false))

    suspend fun enviarRemoto(id: String, vinculo: VinculoEquipo, envio: EnvioEquipo) =
        requireNotNull(api).enviar(autorizar(id, vinculo), envio)

    suspend fun enviarLocal(id: String, envio: EnvioEquipo) {
        val usuario = usuarioActivo(id)
        check(usuario.origenEquipo == null) { "Vuelve a conectar tu cuenta de Equipo para enviar mensajes." }
        val texto = requireNotNull(MensajeEquipo.normalizar(envio.texto))
        val respuesta = envio.respuestaA?.let { referencia ->
            requireNotNull(dao.buscar(referencia.id, referencia.autorId)) { "El mensaje citado ya no está disponible." }.citar()
        }
        dao.guardar(MensajeEquipo(envio.id, usuario.id, usuario.nombre, texto, System.currentTimeMillis(),
            usuario.rol.name, respuesta))
    }

    suspend fun autorizacionDocumental(id: String, miembroId: String): String = withContext(Dispatchers.IO) {
        val registro = leerVinculo(id)?.takeIf { it.id == miembroId }
            ?: error("Ingresa de nuevo al grupo para continuar.")
        autorizar(id, registro)
    }

    suspend fun salir(id: String, vinculo: VinculoEquipo) {
        requireNotNull(api).salir(autorizar(id, vinculo))
    }

    suspend fun borrarVinculo(id: String, vinculo: VinculoEquipo) = withContext(Dispatchers.IO) {
        vinculos.borrar(id, baseUrl, vinculo)
    }

    private fun autorizar(id: String, vinculo: VinculoEquipo): String {
        usuarioActivo(id)
        return "Bearer ${vinculo.token}"
    }

    private fun usuarioActivo(id: String): UsuarioDemo = checkNotNull(auth.sesionActual()?.takeIf { it.id == id }) {
        "Tu sesión ya no está activa."
    }

}
