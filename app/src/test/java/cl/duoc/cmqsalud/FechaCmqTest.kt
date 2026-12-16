package cl.duoc.cmqsalud

import cl.duoc.cmqsalud.ui.components.FechaCmq
import cl.duoc.cmqsalud.ui.theme.Tema
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class FechaCmqTest {
    @Test fun entradaSiempreUsaDiaMesAnio() {
        val abril = LocalDate.of(2027, 4, 5)
        assertEquals(abril, FechaCmq.leer("05042027"))
        assertEquals("05042027", FechaCmq.paraEscribir(abril))
        assertEquals("05/04/2027", FechaCmq.mostrar(abril))
        assertEquals(LocalDate.of(2028, 2, 29), FechaCmq.leer("29022028"))
        for (invalida in listOf("29022027", "31112026", "12312026", "01012101", "201220", "")) {
            assertNull(FechaCmq.leer(invalida))
        }
    }

    @Test fun calendarioYHoraLocalSeConviertenPorSeparado() {
        val dia = LocalDate.of(2026, 12, 25)
        val medianoche = Instant.parse("2026-12-25T00:00:00Z").toEpochMilli()
        assertEquals(medianoche, FechaCmq.aSelector(dia))
        assertEquals(dia, FechaCmq.deSelector(medianoche))
        assertEquals("24/12/2026 21:00", FechaCmq.conHora(medianoche, ZoneId.of("America/Santiago")))
        assertNull(FechaCmq.deSelector(null))
    }

    @Test fun preferenciasAnterioresConservanTemaYUsanClaroPorDefecto() {
        assertEquals(Tema.CLARO, Tema.desdePreferencia(0))
        assertEquals(Tema.CLARO, Tema.desdePreferencia(1))
        assertEquals(Tema.OSCURO, Tema.desdePreferencia(2))
        assertEquals(setOf(Tema.CLARO, Tema.OSCURO), Tema.entries.toSet())
    }
}
