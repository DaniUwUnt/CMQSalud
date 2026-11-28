package cl.duoc.cmqsalud

import cl.duoc.cmqsalud.model.FiltroSeguimiento
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class FiltroSeguimientoTest {
    @Test
    fun encuentraNombresSinDistincionDeMayusculasYDiacriticos() {
        val filtro = FiltroSeguimiento("  anexo de capacitacion  ", null, null)
        assertTrue(filtro.coincideNombre("Anexo anterior", "Anexo de Capacitación"))
        assertFalse(filtro.coincideNombre("Permiso de Capacitación"))
    }

    @Test
    fun incluyeLaFechaFinalCompletaEnLaZonaDelDispositivo() {
        val zona = ZoneId.of("America/Santiago")
        val inicio = LocalDate.of(2026, 9, 5)
        val fin = inicio.plusDays(1)
        val primeraHora = inicio.atStartOfDay(zona).toInstant().toEpochMilli()
        val cambioDeDia = fin.plusDays(1).atStartOfDay(zona).toInstant().toEpochMilli()
        val filtro = FiltroSeguimiento("", inicio, fin, zona)
        assertFalse(filtro.coincideFecha(primeraHora - 1))
        assertTrue(filtro.coincideFecha(primeraHora))
        assertTrue(filtro.coincideFecha(cambioDeDia - 1))
        assertFalse(filtro.coincideFecha(cambioDeDia))
    }
}
