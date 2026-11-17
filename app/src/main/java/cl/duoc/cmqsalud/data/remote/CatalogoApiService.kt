package cl.duoc.cmqsalud.data.remote

import retrofit2.http.GET

/** Gson convierte el objeto de la respuesta y cada elemento de su lista. */
data class CatalogoDto(val tipos: List<TipoDocumentoDto?>?)

data class TipoDocumentoDto(
    val codigo: String?,
    val descripcion: String?,
    val activo: Boolean?
)

interface CatalogoApiService {
    @GET("tipos-documento")
    suspend fun obtenerTipos(): CatalogoDto?
}
