package cl.duoc.cmqsalud

import cl.duoc.cmqsalud.data.PapeleraRetencion
import cl.duoc.cmqsalud.model.ReglasRevision
import cl.duoc.cmqsalud.model.ValidacionRut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReglasProyectoEa3Test {
    @Test
    fun aceptaRutConFormatoYDigitoVerificadorValidos() {
        val entrada = "12.345.678-5"
        val resultado = ValidacionRut.valido(entrada)
        assertTrue(resultado)
    }

    @Test
    fun rechazaRutConDigitoVerificadorIncorrecto() {
        val entrada = "12.345.678-4"
        val resultado = ValidacionRut.valido(entrada)
        assertFalse(resultado)
    }

    @Test
    fun rechazaRutQueContieneTextoAjenoAlFormato() {
        val entrada = "abc12.345.678-5"
        val resultado = ValidacionRut.valido(entrada)
        assertEquals("Las letras extra no forman parte de un RUT.", false, resultado)
        assertEquals(entrada, ValidacionRut.formateado(entrada))
    }

    @Test
    fun exigeMotivoAlRechazarAunqueSeIngresenEspacios() {
        val observacion = "   "
        val error = ReglasRevision.errorRevision(ReglasRevision.RECHAZADO, observacion)
        assertEquals("Indica el motivo del rechazo.", error)
    }

    @Test
    fun permiteAprobarSinObservacion() {
        val observacion = ""
        val error = ReglasRevision.errorRevision(ReglasRevision.APROBADO, observacion)
        assertNull(error)
    }

    @Test
    fun conservaPapeleraHastaElLimiteExactoDeVeinteDias() {
        val eliminadoEn = 1_700_000_000_000L
        val limite = eliminadoEn + 1_728_000_000L
        val antes = PapeleraRetencion.vencido(eliminadoEn, limite - 1L)
        val alCumplirse = PapeleraRetencion.vencido(eliminadoEn, limite)
        assertFalse(antes)
        assertTrue(alCumplirse)
    }
}
