package cl.duoc.cmqsalud

import cl.duoc.cmqsalud.data.CatalogoRepository
import cl.duoc.cmqsalud.data.OrigenCatalogo
import cl.duoc.cmqsalud.data.ResultadoCatalogo
import cl.duoc.cmqsalud.data.opcionesDelCatalogo
import cl.duoc.cmqsalud.data.remote.CatalogoDto
import cl.duoc.cmqsalud.data.remote.RetrofitCatalogo
import cl.duoc.cmqsalud.data.remote.TipoDocumentoDto
import cl.duoc.cmqsalud.model.TipoDocumental
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class CatalogoRepositoryTest {
    @Test
    fun conservaOrdenYFiltraCodigosDesconocidosDuplicadosODesactivados() {
        val entrada = CatalogoDto(listOf(
            TipoDocumentoDto("CERTIFICADO", " Constancia laboral ", true),
            TipoDocumentoDto("FUERA_DEL_MVP", "Otro", true),
            TipoDocumentoDto("ANTECEDENTE_SENSIBLE", "Categoría de una versión anterior", true),
            TipoDocumentoDto("PERMISO", null, false),
            TipoDocumentoDto("certificado", "Repetido", true),
            null,
            TipoDocumentoDto("CONTRATO", null, true)
        ))
        val opciones = opcionesDelCatalogo(entrada)
        assertEquals(listOf(TipoDocumental.CERTIFICADO, TipoDocumental.CONTRATO), opciones.map { it.tipo })
        assertEquals("Constancia laboral", opciones.first().descripcion)
    }

    @Test
    fun retrofitEnviaGetYConvierteLaRespuestaJson() = runBlocking {
        MockWebServer().use { servidor ->
            servidor.enqueue(MockResponse().setHeader("Content-Type", "application/json")
                .setBody("""{"tipos":[{"codigo":"PERMISO","descripcion":"Permiso de prueba","activo":true}]}"""))
            val repository = CatalogoRepository(RetrofitCatalogo.crearServicio(servidor.url("/").toString()))
            val respuesta = repository.obtener() as ResultadoCatalogo.Disponible
            val solicitud = requireNotNull(servidor.takeRequest(2, TimeUnit.SECONDS))
            assertEquals("GET", solicitud.method)
            assertEquals("/tipos-documento", solicitud.path)
            assertEquals(OrigenCatalogo.API, respuesta.origen)
            assertEquals(TipoDocumental.PERMISO, respuesta.opciones.single().tipo)
            assertEquals("Permiso de prueba", respuesta.opciones.single().descripcion)
        }
    }

    @Test
    fun informaUnErrorHttpYSigueOfreciendoElCatalogoLocal() = runBlocking {
        MockWebServer().use { servidor ->
            servidor.enqueue(MockResponse().setResponseCode(503).setBody("""{"mensaje":"Servicio no disponible"}"""))
            val repository = CatalogoRepository(RetrofitCatalogo.crearServicio(servidor.url("/").toString()))
            val respuesta = repository.obtener() as ResultadoCatalogo.Fallo
            assertTrue(respuesta.mensaje.contains("HTTP 503"))
            assertEquals(OrigenCatalogo.LOCAL, repository.catalogoLocal().origen)
            assertTrue(repository.catalogoLocal().opciones.any { it.tipo == TipoDocumental.PERMISO })
        }
    }

    @Test
    fun unaRespuestaSinListaSeVuelveError() = runBlocking {
        MockWebServer().use { servidor ->
            servidor.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"otraClave":[]}"""))
            val repository = CatalogoRepository(RetrofitCatalogo.crearServicio(servidor.url("/").toString()))
            val resultado = repository.obtener()
            assertEquals(ResultadoCatalogo.Fallo("El servicio devolvió un catálogo inválido."), resultado)
        }
    }
}
