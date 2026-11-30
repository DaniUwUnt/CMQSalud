package cl.duoc.cmqsalud

import cl.duoc.cmqsalud.data.ConfiguracionServidor
import cl.duoc.cmqsalud.data.leerCodigoSala
import cl.duoc.cmqsalud.data.normalizarUrlServidor
import cl.duoc.cmqsalud.data.remote.solicitudConPase
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.Base64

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

    @Test
    fun elCodigoSoloAutorizaLaDireccionDeLaSala() {
        val servidor = "https://cmq-demo.run.pinggy-free.link/"
        val pase = "a".repeat(43)
        val certificado = "MIIBRDCB66ADAgECAgkAmns96gGkl2MwCgYIKoZIzj0EAwIwKDEmMCQGA1UEAxMdY2VydGlmaWNhZG8t" +
            "ZGUtcHJ1ZWJhLmV4YW1wbGUwHhcNMjYxMTMwMTIyNjM5WhcNMjYxMjAyMTIyNzM5WjAoMSYwJAYDVQQD" +
            "Ex1jZXJ0aWZpY2Fkby1kZS1wcnVlYmEuZXhhbXBsZTBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABFL4" +
            "AKPD6bitoxIMMKZqAVq2XC6Na87LNZgCQt1rWpC4ByYs65A5E97RkufQi2wePlvea3y9MVwKvOPB4n6u" +
            "cX0wCgYIKoZIzj0EAwIDSAAwRQIgdhrQub4G5/QBe3Aggd/MKALjG4qS/rF4QDUYSJVsXSACIQCpMsXm" +
            "V9FCKsLzUcdJ5a3KOVFsNtd4bI/TRg0yqlTX7Q=="
        val codigo = "CMQ1." + Base64.getUrlEncoder().withoutPadding()
            .encodeToString("$servidor\ncupo_1\n$pase\n$certificado".encodeToByteArray())

        assertEquals(pase, leerCodigoSala(codigo, servidor)?.acceso)
        assertEquals(servidor, leerCodigoSala(codigo)?.origen)
        assertEquals("cupo_1", leerCodigoSala(codigo, servidor)?.invitacion)
        assertNull(leerCodigoSala(codigo, "https://otra-sala.run.pinggy-free.link/"))
        assertNull(leerCodigoSala(codigo, "https://cmq-demo.run.pinggy-free.link.example/"))
        assertNull(leerCodigoSala("CMQ1.%", servidor))
    }

    @Test
    fun importarUnaInvitacionDeCloudflareConservaSuUrlYElBearerDeEquipo() {
        val origen = "https://equipo.cmq.example/"
        val pase = checkNotNull(leerCodigoSala(codigoCloudflare(origen)))
        val peticion = Request.Builder().url("${origen}equipo")
            .header("Authorization", "Bearer cuenta-de-prueba")
            .build()
        val autorizada = solicitudConPase(peticion, pase)

        assertEquals(origen, pase.origen)
        assertEquals("cupo_2", pase.invitacion)
        assertEquals("Bearer cuenta-de-prueba", autorizada.header("Authorization"))
        assertEquals("cliente-de-prueba.access", autorizada.header("CF-Access-Client-Id"))
        assertEquals("secreto-del-dispositivo", autorizada.header("CF-Access-Client-Secret"))
        assertEquals("a".repeat(43), autorizada.header("X-CMQ-Pase"))
    }

    @Test
    fun elPaseDeCloudflareQuedaLimitadoAlOrigenYNoSeAdmiteEnUnTunelTemporal() {
        val origen = "https://equipo.cmq.example/"
        val codigo = codigoCloudflare(origen)
        val pase = checkNotNull(leerCodigoSala(codigo))
        assertNull(leerCodigoSala(codigo, "https://otra-sala.cmq.example/"))
        assertNull(leerCodigoSala(codigoCloudflare("https://enlace.trycloudflare.com/")))
        assertNull(leerCodigoSala(codigoCloudflare("https://equipo.cmq.example:8443/")))
        assertNull(leerCodigoSala(codigoCloudflare(origen, "secreto\r\nX-Extra: valor")))
        for (destino in listOf("http://equipo.cmq.example/equipo", "https://otro.example/equipo",
            "https://equipo.cmq.example:8443/equipo")) {
            assertThrows(IOException::class.java) {
                solicitudConPase(Request.Builder().url(destino).build(), pase)
            }
        }
    }

    private fun codigoCloudflare(origen: String, secreto: String = "secreto-del-dispositivo"): String {
        val datos = listOf(origen, "cupo_2", "a".repeat(43), "cliente-de-prueba.access", secreto)
        return "CMQ2." + Base64.getUrlEncoder().withoutPadding()
            .encodeToString(datos.joinToString("\n").encodeToByteArray())
    }
}
