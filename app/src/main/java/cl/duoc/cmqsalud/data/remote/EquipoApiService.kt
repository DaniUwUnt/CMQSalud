package cl.duoc.cmqsalud.data.remote

import cl.duoc.cmqsalud.model.MensajeEquipo
import cl.duoc.cmqsalud.model.MiembroEquipo
import cl.duoc.cmqsalud.model.ReferenciaMensaje
import cl.duoc.cmqsalud.data.RolDemo
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT

internal fun modeloDispositivo(): String =
    listOfNotNull(android.os.Build.MANUFACTURER, android.os.Build.MODEL).joinToString(" ").trim().take(80)
        .ifBlank { "Android" }

data class AccesoEquipo(val fecha: Long, val dispositivo: String)
data class InvitacionEquipo(val codigo: String, val foto: String?, val dispositivo: String = modeloDispositivo())
data class IngresoEquipo(
    val correo: String,
    val clave: String,
    val conectar: Boolean = false,
    val foto: String? = null,
    val invitacion: String? = null,
    val dispositivo: String? = if (conectar) modeloDispositivo() else null
)
data class CuentaPublicadaEquipo(
    val id: String?, val nombre: String?, val rol: RolDemo?, val unidad: String?, val cargo: String?
)
data class SesionEquipo(
    val token: String? = null, val segundos: Long = 0, val vinculo: VinculoEquipo? = null,
    val cuenta: CuentaPublicadaEquipo? = null
)
data class CuentaParaEquipo(
    val id: String, val correo: String, val nombre: String, val cargo: String,
    val rol: String, val unidad: String, val accesoSensible: Boolean, val habilitada: Boolean,
    val salt: String, val claveHash: String
)
data class CuentasParaEquipo(val cuentas: List<CuentaParaEquipo>)
data class PublicacionCuentas(val total: Int)
data class VinculoEquipo(val id: String, val token: String)
data class PerfilEquipoRemoto(val cargo: String, val rol: String, val foto: String?)
data class PresenciaEquipo(val enLinea: Boolean, val perfil: PerfilEquipoRemoto? = null, val escribiendo: Boolean = false)
data class EnvioEquipo(val id: String, val texto: String, val respuestaA: ReferenciaMensaje? = null)
data class GrupoEquipo(val miembros: List<MiembroEquipo>, val mensajes: List<MensajeEquipo>, val versionGrupo: Int = 0)

interface EquipoApiService {
    @GET("equipo/sesiones")
    suspend fun historial(@Header("Authorization") autorizacion: String): List<AccesoEquipo>

    @POST("equipo/sesiones")
    suspend fun iniciarSesion(@Body ingreso: IngresoEquipo): SesionEquipo

    @PUT("equipo/cuentas")
    suspend fun publicarCuentas(
        @Header("Authorization") autorizacion: String,
        @Body cuentas: CuentasParaEquipo
    ): PublicacionCuentas

    @POST("equipo/integrantes")
    suspend fun unirse(@Header("Authorization") autorizacion: String, @Body invitacion: InvitacionEquipo): VinculoEquipo

    @GET("equipo")
    suspend fun consultar(@Header("Authorization") autorizacion: String): GrupoEquipo

    @PUT("equipo/presencia")
    suspend fun presencia(@Header("Authorization") autorizacion: String, @Body presencia: PresenciaEquipo)

    @POST("equipo/mensajes")
    suspend fun enviar(@Header("Authorization") autorizacion: String, @Body mensaje: EnvioEquipo): GrupoEquipo

    @DELETE("equipo/integrantes/yo")
    suspend fun salir(@Header("Authorization") autorizacion: String)
}
