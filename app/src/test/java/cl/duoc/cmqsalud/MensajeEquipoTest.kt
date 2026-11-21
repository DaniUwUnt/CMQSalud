package cl.duoc.cmqsalud

import cl.duoc.cmqsalud.model.MensajeEquipo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MensajeEquipoTest {
    @Test
    fun conservaSaltosDeLineaYRecortaExtremos() {
        val texto = "  Aviso de prueba\nSegunda línea  "
        assertEquals("Aviso de prueba\nSegunda línea", MensajeEquipo.normalizar(texto))
    }

    @Test
    fun rechazaBlancos() {
        assertNull(MensajeEquipo.normalizar(" \n\t "))
    }

    @Test
    fun admiteElLimiteYRechazaUnCaracterAdicional() {
        val limite = "a".repeat(MensajeEquipo.MAX_TEXTO)
        assertEquals(limite, MensajeEquipo.normalizar(limite))
        assertNull(MensajeEquipo.normalizar(limite + "a"))
    }
}
