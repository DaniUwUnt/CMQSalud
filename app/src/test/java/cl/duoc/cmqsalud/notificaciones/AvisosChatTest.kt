package cl.duoc.cmqsalud.notificaciones

import cl.duoc.cmqsalud.model.MensajeEquipo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AvisosChatTest {
    private val anterior = MensajeEquipo("1", "colega", "Cuenta de prueba", "Anterior", 1L)
    private val propio = MensajeEquipo("2", "mi-cuenta", "Mi cuenta", "Mensaje propio", 2L)
    private val entrante = MensajeEquipo("3", "colega", "Cuenta de prueba", "Mensaje nuevo", 3L)

    @Test
    fun elPrimerLoteNoNotificaMensajesHistoricos() {
        assertTrue(mensajesEntrantes(listOf(entrante, anterior), null, "mi-cuenta").isEmpty())
    }

    @Test
    fun avisaSoloMensajesNuevosDeOtrasCuentas() {
        val conocidos = setOf(anterior.claveChat())
        val lote = listOf(entrante, propio, anterior)

        assertEquals(listOf(entrante), mensajesEntrantes(lote, conocidos, "mi-cuenta"))
        assertTrue(mensajesEntrantes(lote, lote.map(MensajeEquipo::claveChat).toSet(), "mi-cuenta").isEmpty())
    }
}
