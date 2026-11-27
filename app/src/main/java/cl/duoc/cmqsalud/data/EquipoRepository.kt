package cl.duoc.cmqsalud.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import cl.duoc.cmqsalud.data.remote.EnvioEquipo
import cl.duoc.cmqsalud.data.remote.AdjuntoGrupo
import cl.duoc.cmqsalud.data.remote.DocumentoGrupo
import cl.duoc.cmqsalud.data.remote.DocumentoParaCompartir
import cl.duoc.cmqsalud.data.remote.EquipoApiService
import cl.duoc.cmqsalud.data.remote.GrupoEquipo
import cl.duoc.cmqsalud.data.remote.InvitacionEquipo
import cl.duoc.cmqsalud.data.remote.PerfilEquipoRemoto
import cl.duoc.cmqsalud.data.remote.PresenciaEquipo
import cl.duoc.cmqsalud.data.remote.RetrofitCatalogo
import cl.duoc.cmqsalud.data.remote.VinculoEquipo
import cl.duoc.cmqsalud.model.MensajeEquipo
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.TipoDocumental
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID

class EquipoRepository(
    context: Context,
    private val auth: AuthRepository,
    private val dao: EquipoDao,
    private val api: EquipoApiService?,
    private val baseUrl: String
) {
    private val contexto = context.applicationContext
    private val carpeta = File(context.noBackupFilesDir, "grupo_compartido")
    val servicioConfigurado = api != null
    private val documentosGrupo by lazy {
        baseUrl.takeIf { api != null && it.isNotBlank() }?.let(RetrofitCatalogo::crearDocumentosGrupo)
    }

    private var perfilEnCache: Triple<String, Long, PerfilEquipoRemoto>? = null

    fun grupoLocal(id: String) = auth.cambios.map {
        auth.directorioLocal(id).map { it.copy(foto = auth.avatarEquipo(id, it.id)) } to auth.rolesEquipo(id)
    }.combine(dao.observar()) { (miembros, roles), mensajes ->
        val historial = if (miembros.isEmpty()) emptyList() else mensajes.map { mensaje ->
            if (mensaje.rolAutor != null) mensaje else mensaje.copy(rolAutor = roles[mensaje.autorId])
        }
        GrupoEquipo(miembros, historial)
    }.flowOn(Dispatchers.IO)

    fun leerVinculo(id: String): VinculoEquipo? = runCatching {
        if (api == null || auth.sesionActual()?.id != id) return null
        val datos = leerArchivo(archivo(id)) ?: leerArchivo(archivoAnterior(id)) ?: return null
        VinculoEquipo(datos.getString("id"), datos.getString("token"))
    }.getOrNull()

    suspend fun unirse(id: String, codigo: String, alias: String): VinculoEquipo {
        val perfil = perfilCompartido(id)
        require(codigo.isNotBlank() && alias.isNotBlank()) { "Escribe la invitación y tu alias de prueba." }
        val vinculo = requireNotNull(api).unirse(
            InvitacionEquipo(codigo.trim(), alias.trim(), perfil.cargo, perfil.rol, perfil.foto)
        )
        withContext(Dispatchers.IO) {
            usuarioActivo(id)
            val datos = JSONObject().put("origen", baseUrl).put("id", vinculo.id).put("token", vinculo.token)
            archivo(id).escribir { it.write(datos.toString().encodeToByteArray()) }
        }
        return vinculo
    }

    suspend fun consultar(id: String, vinculo: VinculoEquipo) =
        requireNotNull(api).consultar(autorizar(id, vinculo))

    suspend fun presencia(id: String, vinculo: VinculoEquipo, previo: PerfilEquipoRemoto?, escribiendo: Boolean): PerfilEquipoRemoto {
        val perfil = perfilCompartido(id)
        requireNotNull(api).presencia(autorizar(id, vinculo), PresenciaEquipo(true, perfil.takeIf { it != previo }, escribiendo))
        return perfil
    }

    private suspend fun perfilCompartido(id: String): PerfilEquipoRemoto {
        val usuario = usuarioActivo(id)
        val version = auth.cambios.value
        perfilEnCache?.let { (cuenta, cambio, perfil) -> if (cuenta == id && cambio == version) return perfil }
        val avatar = withContext(Dispatchers.IO) { auth.avatarEquipo(id, id) }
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
        val texto = requireNotNull(MensajeEquipo.normalizar(envio.texto))
        val respuesta = envio.respuestaA?.let { referencia ->
            requireNotNull(dao.buscar(referencia.id, referencia.autorId)) { "El mensaje citado ya no está disponible." }.citar()
        }
        dao.guardar(MensajeEquipo(envio.id, usuario.id, usuario.nombre, texto, System.currentTimeMillis(),
            usuario.rol.name, respuesta))
    }

    fun puedePublicar(id: String, documento: Documento): Boolean {
        val usuario = auth.sesionActual()?.takeIf { it.id == id } ?: return false
        return (documento.creadoPorId == id || documento.titularId == id) &&
            documento.deletedAt == null && !documento.soloEstado &&
            TipoDocumental.entries.any { it.nombre == documento.tipo && !it.sensible } &&
            AlcanceDocumental.acceso(usuario, documento, auth.buscarTitular(documento.titularId)) ==
            AlcanceDocumental.Acceso.COMPLETO
    }

    suspend fun publicar(id: String, vinculo: VinculoEquipo, documento: Documento) {
        require(puedePublicar(id, documento)) { "Solo puedes compartir una copia de tus documentos habilitados." }
        val adjuntos = withContext(Dispatchers.IO) { ArchivosGrupo.preparar(contexto, documento.archivos()) }
        requireNotNull(documentosGrupo).publicar(autorizar(id, vinculo), DocumentoParaCompartir(
            documento.id, documento.nombre, documento.tipo, documento.descripcion, documento.estado, adjuntos
        ))
    }

    suspend fun consultarDocumentos(id: String, vinculo: VinculoEquipo) =
        requireNotNull(documentosGrupo).consultar(autorizar(id, vinculo))

    suspend fun abrirAdjunto(id: String, vinculo: VinculoEquipo, documento: DocumentoGrupo, adjunto: AdjuntoGrupo): Uri {
        val cuerpo = requireNotNull(documentosGrupo).descargar(
            autorizar(id, vinculo), documento.autorId, documento.id, adjunto.indice
        )
        return withContext(Dispatchers.IO) { ArchivosGrupo.guardarTemporal(contexto, adjunto, cuerpo) }
    }

    suspend fun retirarDocumento(id: String, vinculo: VinculoEquipo, documento: DocumentoGrupo) {
        require(documento.autorId == vinculo.id)
        requireNotNull(documentosGrupo).retirar(autorizar(id, vinculo), documento.id)
    }

    suspend fun salir(id: String, vinculo: VinculoEquipo) {
        requireNotNull(api).salir(autorizar(id, vinculo))
        borrarVinculo(id)
    }

    suspend fun borrarVinculo(id: String) = withContext(Dispatchers.IO) {
        archivo(id).delete()
        val anterior = archivoAnterior(id)
        if (leerArchivo(anterior) != null) anterior.delete()
    }

    private fun autorizar(id: String, vinculo: VinculoEquipo): String {
        usuarioActivo(id)
        return "Bearer ${vinculo.token}"
    }

    private fun usuarioActivo(id: String): UsuarioDemo = checkNotNull(auth.sesionActual()?.takeIf { it.id == id }) {
        "Tu sesión ya no está activa."
    }

    private val huellaServidor = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(MessageDigest.getInstance("SHA-256").digest(baseUrl.encodeToByteArray()))

    private fun leerArchivo(archivo: AtomicFile) = runCatching {
        JSONObject(archivo.readFully().decodeToString()).takeIf { it.getString("origen") == baseUrl }
    }.getOrNull()

    private fun archivo(id: String) = AtomicFile(File(carpeta, "${UUID.fromString(id)}-$huellaServidor.json"))
    private fun archivoAnterior(id: String) = AtomicFile(File(carpeta, "${UUID.fromString(id)}.json"))
}
