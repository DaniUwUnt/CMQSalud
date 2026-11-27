package cl.duoc.cmqsalud.data.remote

import cl.duoc.cmqsalud.model.MensajeEquipo
import cl.duoc.cmqsalud.model.MiembroEquipo
import cl.duoc.cmqsalud.model.ReferenciaMensaje
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT

data class InvitacionEquipo(
    val codigo: String, val nombre: String, val cargo: String, val rol: String, val foto: String?
)
data class VinculoEquipo(val id: String, val token: String)
data class PerfilEquipoRemoto(val cargo: String, val rol: String, val foto: String?)
data class PresenciaEquipo(val enLinea: Boolean, val perfil: PerfilEquipoRemoto? = null, val escribiendo: Boolean = false)
data class EnvioEquipo(val id: String, val texto: String, val respuestaA: ReferenciaMensaje? = null)
data class GrupoEquipo(val miembros: List<MiembroEquipo>, val mensajes: List<MensajeEquipo>, val versionGrupo: Int = 0)

interface EquipoApiService {
    @POST("equipo/integrantes")
    suspend fun unirse(@Body invitacion: InvitacionEquipo): VinculoEquipo

    @GET("equipo")
    suspend fun consultar(@Header("Authorization") autorizacion: String): GrupoEquipo

    @PUT("equipo/presencia")
    suspend fun presencia(@Header("Authorization") autorizacion: String, @Body presencia: PresenciaEquipo)

    @POST("equipo/mensajes")
    suspend fun enviar(@Header("Authorization") autorizacion: String, @Body mensaje: EnvioEquipo): GrupoEquipo

    @DELETE("equipo/integrantes/yo")
    suspend fun salir(@Header("Authorization") autorizacion: String)
}
