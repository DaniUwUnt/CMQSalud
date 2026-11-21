package cl.duoc.cmqsalud.data

import android.content.Context
import android.util.AtomicFile
import cl.duoc.cmqsalud.data.remote.EnvioEquipo
import cl.duoc.cmqsalud.data.remote.EquipoApiService
import cl.duoc.cmqsalud.data.remote.GrupoEquipo
import cl.duoc.cmqsalud.data.remote.InvitacionEquipo
import cl.duoc.cmqsalud.data.remote.PresenciaEquipo
import cl.duoc.cmqsalud.data.remote.VinculoEquipo
import cl.duoc.cmqsalud.model.MensajeEquipo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

class EquipoRepository(
    context: Context,
    private val auth: AuthRepository,
    private val dao: EquipoDao,
    private val api: EquipoApiService?,
    private val baseUrl: String
) {
    private val carpeta = File(context.noBackupFilesDir, "grupo_compartido")
    val servicioConfigurado = api != null

    fun grupoLocal(id: String) = auth.cambios.combine(dao.observar()) { _, mensajes ->
        val miembros = auth.directorioLocal(id)
        GrupoEquipo(miembros, if (miembros.isEmpty()) emptyList() else mensajes)
    }.flowOn(Dispatchers.IO)

    fun leerVinculo(id: String): VinculoEquipo? = runCatching {
        if (api == null || auth.sesionActual()?.id != id) return null
        val datos = JSONObject(archivo(id).readFully().decodeToString())
        if (datos.getString("origen") != baseUrl) return null
        VinculoEquipo(datos.getString("id"), datos.getString("token"))
    }.getOrNull()

    suspend fun unirse(id: String, codigo: String, alias: String): VinculoEquipo {
        val usuario = usuarioActivo(id)
        require(codigo.isNotBlank() && alias.isNotBlank()) { "Escribe la invitación y tu alias de prueba." }
        val vinculo = requireNotNull(api).unirse(InvitacionEquipo(codigo.trim(), alias.trim(), usuario.cargo))
        withContext(Dispatchers.IO) {
            usuarioActivo(id)
            val datos = JSONObject().put("origen", baseUrl).put("id", vinculo.id).put("token", vinculo.token)
            archivo(id).escribir { it.write(datos.toString().encodeToByteArray()) }
        }
        return vinculo
    }

    suspend fun consultar(id: String, vinculo: VinculoEquipo) =
        requireNotNull(api).consultar(autorizar(id, vinculo))

    suspend fun presencia(id: String, vinculo: VinculoEquipo) =
        requireNotNull(api).presencia(autorizar(id, vinculo), PresenciaEquipo(true))

    // La señal de salida también se intenta cuando la app recién cerró la sesión local.
    suspend fun desconectar(vinculo: VinculoEquipo) =
        requireNotNull(api).presencia("Bearer ${vinculo.token}", PresenciaEquipo(false))

    suspend fun enviarRemoto(id: String, vinculo: VinculoEquipo, envio: EnvioEquipo) =
        requireNotNull(api).enviar(autorizar(id, vinculo), envio)

    suspend fun enviarLocal(id: String, envio: EnvioEquipo) {
        val usuario = usuarioActivo(id)
        val texto = requireNotNull(MensajeEquipo.normalizar(envio.texto))
        dao.guardar(MensajeEquipo(envio.id, usuario.id, usuario.nombre, texto, System.currentTimeMillis()))
    }

    suspend fun salir(id: String, vinculo: VinculoEquipo) {
        requireNotNull(api).salir(autorizar(id, vinculo))
        borrarVinculo(id)
    }

    suspend fun borrarVinculo(id: String) = withContext(Dispatchers.IO) { archivo(id).delete() }

    private fun autorizar(id: String, vinculo: VinculoEquipo): String {
        usuarioActivo(id)
        return "Bearer ${vinculo.token}"
    }

    private fun usuarioActivo(id: String): UsuarioDemo = checkNotNull(auth.sesionActual()?.takeIf { it.id == id }) {
        "Tu sesión ya no está activa."
    }

    private fun archivo(id: String) = AtomicFile(File(carpeta, "${UUID.fromString(id)}.json"))
}
