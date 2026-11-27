package cl.duoc.cmqsalud.data.remote

import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Streaming

data class AdjuntoGrupo(val indice: Int, val nombre: String, val mime: String, val bytes: Int)

data class DocumentoGrupo(
    val autorId: String,
    val id: Int,
    val autor: String,
    val nombre: String,
    val tipo: String,
    val descripcion: String,
    val estado: String,
    val fecha: Long,
    val adjuntos: List<AdjuntoGrupo>
)

data class AdjuntoParaCompartir(val nombre: String, val datos: String)

data class DocumentoParaCompartir(
    val id: Int,
    val nombre: String,
    val tipo: String,
    val descripcion: String,
    val estado: String,
    val adjuntos: List<AdjuntoParaCompartir>
)

interface DocumentosGrupoApiService {
    @GET("equipo/documentos")
    suspend fun consultar(@Header("Authorization") autorizacion: String): List<DocumentoGrupo>

    @PUT("equipo/documentos")
    suspend fun publicar(@Header("Authorization") autorizacion: String, @Body documento: DocumentoParaCompartir)

    @Streaming
    @GET("equipo/documentos/{autor}/{documento}/adjuntos/{indice}")
    suspend fun descargar(
        @Header("Authorization") autorizacion: String, @Path("autor") autor: String,
        @Path("documento") documento: Int, @Path("indice") indice: Int
    ): ResponseBody

    @DELETE("equipo/documentos/{documento}")
    suspend fun retirar(@Header("Authorization") autorizacion: String, @Path("documento") documento: Int)
}
