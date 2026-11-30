package cl.duoc.cmqsalud.data.remote

import cl.duoc.cmqsalud.data.UsuarioDemo
import cl.duoc.cmqsalud.model.CambioDocumento
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.EventoAuditoriaDocumento
import cl.duoc.cmqsalud.model.MovimientoDocumental
import cl.duoc.cmqsalud.model.GestionDocumento
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

data class FichaDocumentalEnLinea(
    val documento: Documento, val revisar: Boolean, val corregir: Boolean,
    val retirar: Boolean, val borrar: Boolean
)

data class MesaDocumental(
    val version: String, val cuenta: UsuarioDemo, val titulares: List<UsuarioDemo>,
    val documentos: List<FichaDocumentalEnLinea>, val historial: List<EventoAuditoriaDocumento>,
    val cambios: List<CambioDocumento>,
    val movimientos: List<MovimientoDocumental>? = null
)

data class AdjuntoCargaEnLinea(val nombre: String? = null, val datos: String? = null, val archivo: Int? = null)

data class RegistroEnLinea(
    val operacion: String, val titularId: String?, val tipo: String,
    val nombre: String, val descripcion: String, val adjuntos: List<AdjuntoCargaEnLinea>,
    val gestion: GestionDocumento? = null
)

data class AccionEnLinea(
    val accion: String, val revision: Long, val estado: String? = null, val motivo: String? = null,
    val cambioId: Long? = null, val reenvio: Long? = null, val nombre: String? = null,
    val descripcion: String? = null, val adjuntos: List<AdjuntoCargaEnLinea>? = null,
    val gestion: GestionDocumento? = null
)

data class RegistroConfirmado(val id: Int)

interface DocumentosEnLineaApi {
    @GET("documentos")
    suspend fun observar(@Header("Authorization") autorizacion: String, @Query("version") version: String?): Response<MesaDocumental>

    @POST("documentos")
    suspend fun guardar(@Header("Authorization") autorizacion: String, @Body registro: RegistroEnLinea): RegistroConfirmado

    @POST("documentos/sensibles")
    suspend fun guardarSensible(
        @Header("Authorization") autorizacion: String, @Body registro: RegistroEnLinea
    ): RegistroConfirmado

    @POST("documentos/{documento}/acciones")
    suspend fun ejecutar(
        @Header("Authorization") autorizacion: String, @Path("documento") documento: Int, @Body accion: AccionEnLinea
    )

    @Streaming
    @GET("documentos/{documento}/adjuntos/{archivo}")
    suspend fun descargar(
        @Header("Authorization") autorizacion: String, @Path("documento") documento: Int, @Path("archivo") archivo: Int
    ): ResponseBody
}
