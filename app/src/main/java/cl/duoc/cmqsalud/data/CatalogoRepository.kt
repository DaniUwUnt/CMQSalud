package cl.duoc.cmqsalud.data

import cl.duoc.cmqsalud.data.remote.CatalogoApiService
import cl.duoc.cmqsalud.data.remote.CatalogoDto
import cl.duoc.cmqsalud.model.OpcionTipoDocumental
import cl.duoc.cmqsalud.model.TipoDocumental
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException
import java.util.Locale

enum class OrigenCatalogo { API, LOCAL }

sealed interface ResultadoCatalogo {
    data class Disponible(
        val opciones: List<OpcionTipoDocumental>,
        val origen: OrigenCatalogo
    ) : ResultadoCatalogo
    data class Fallo(val mensaje: String) : ResultadoCatalogo
}

internal fun opcionesDelCatalogo(respuesta: CatalogoDto): List<OpcionTipoDocumental> {
    val filas = requireNotNull(respuesta.tipos) { "La respuesta no contiene la lista de tipos." }
    val tiposPorCodigo = TipoDocumental.entries.associateBy { it.name }
    return filas.mapNotNull { fila ->
        val codigo = fila?.codigo?.trim()?.uppercase(Locale.ROOT)
        val tipo = tiposPorCodigo[codigo] ?: return@mapNotNull null
        if (fila?.activo != true) return@mapNotNull null
        val descripcion = fila.descripcion?.trim()?.take(160)?.takeIf { it.isNotEmpty() }
        OpcionTipoDocumental(tipo, descripcion)
    }.distinctBy { it.tipo }
}

class CatalogoRepository(private val api: CatalogoApiService?) {
    val tieneServidor = api != null

    fun catalogoLocal() = ResultadoCatalogo.Disponible(
        TipoDocumental.entries.map { OpcionTipoDocumental(it) },
        OrigenCatalogo.LOCAL
    )

    suspend fun obtener(): ResultadoCatalogo {
        val servicio = api ?: return catalogoLocal()
        return try {
            val respuesta = requireNotNull(servicio.obtenerTipos())
            ResultadoCatalogo.Disponible(opcionesDelCatalogo(respuesta), OrigenCatalogo.API)
        } catch (error: CancellationException) {
            throw error
        } catch (error: HttpException) {
            ResultadoCatalogo.Fallo("El servicio respondió con un error (HTTP ${error.code()}).")
        } catch (_: JsonParseException) {
            ResultadoCatalogo.Fallo("El servicio devolvió un catálogo inválido.")
        } catch (_: MalformedJsonException) {
            ResultadoCatalogo.Fallo("El servicio devolvió un catálogo inválido.")
        } catch (_: IllegalArgumentException) {
            ResultadoCatalogo.Fallo("El servicio devolvió un catálogo inválido.")
        } catch (_: IllegalStateException) {
            ResultadoCatalogo.Fallo("El servicio devolvió un catálogo inválido.")
        } catch (_: IOException) {
            ResultadoCatalogo.Fallo("No se pudo conectar con el catálogo de documentos.")
        }
    }
}
