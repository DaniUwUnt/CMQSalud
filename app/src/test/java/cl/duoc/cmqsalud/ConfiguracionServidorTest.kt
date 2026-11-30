package cl.duoc.cmqsalud

import cl.duoc.cmqsalud.data.ConfiguracionServidor
import cl.duoc.cmqsalud.data.normalizarUrlServidor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfiguracionServidorTest {
    @Test
    fun conservaElPrefijoDeUnServicioHttps() {
        assertEquals("https://cmq.example/api/", normalizarUrlServidor(" https://cmq.example/api ", false))
        assertEquals("", normalizarUrlServidor(" ", false))
    }

    @Test
    fun habilitaElPuenteUsbSoloEnPruebas() {
        assertEquals("http://127.0.0.1:8765/", normalizarUrlServidor("http://127.0.0.1:8765", true))
        assertNull(normalizarUrlServidor("http://127.0.0.1:8765", false))
        assertNull(normalizarUrlServidor("http://cmq.example/api", true))
    }

    @Test
    fun rechazaCredencialesParametrosYFragmentos() {
        assertNull(normalizarUrlServidor("https://persona:clave@cmq.example/", true))
        assertNull(normalizarUrlServidor("https://cmq.example/?parametro=1", true))
        assertNull(normalizarUrlServidor("https://cmq.example/#fragmento", true))
    }

    @Test
    fun reconoceElDominioDeUnaSalaPublica() {
        assertTrue(ConfiguracionServidor.esSalaPublicaDePrueba("https://sala-demo.trycloudflare.com/"))
        assertFalse(ConfiguracionServidor.esSalaPublicaDePrueba("https://sala-demo.trycloudflare.com.example/"))
        assertFalse(ConfiguracionServidor.esSalaPublicaDePrueba("https://privada.cmq.example/trycloudflare.com/"))
    }
}
