package cl.duoc.cmqsalud.notificaciones

import cl.duoc.cmqsalud.model.AvisoDocumental
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AvisosDocumentalesTest {
    @Test
    fun unaSalaNuevaPuedeReutilizarElIdentificadorDeUnDocumento() {
        val recibido = AvisoDocumental("persona/pendiente-1", 1000L, "Certificado pendiente de revisión", 1)
        val otroRegistro = recibido.copy(fecha = 3000L)

        assertEquals(recibido.claveDeEntrega(), recibido.copy().claveDeEntrega())
        assertNotEquals(recibido.claveDeEntrega(), otroRegistro.claveDeEntrega())
    }
}
