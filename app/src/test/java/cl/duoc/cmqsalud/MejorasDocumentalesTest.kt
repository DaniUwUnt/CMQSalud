package cl.duoc.cmqsalud

import cl.duoc.cmqsalud.data.avisoPlazo
import cl.duoc.cmqsalud.data.mensajeInvitacion
import cl.duoc.cmqsalud.data.registrosInforme
import cl.duoc.cmqsalud.model.*
import cl.duoc.cmqsalud.ui.screens.ConsumoAdjuntos
import cl.duoc.cmqsalud.ui.screens.documentosDelMes
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class MejorasDocumentalesTest {
    private val hoy = LocalDate.of(2026, 12, 15)
    private val inicio = hoy.withDayOfMonth(1).toEpochDay()
    private val fin = hoy.plusMonths(1).withDayOfMonth(1).toEpochDay()
    private fun doc(dias: Long) = Documento(1, "Ensayo", tipo = "Certificado", funcionario = "Titular",
        fechaCarga = 1000L, fechaLimite = hoy.plusDays(dias).toEpochDay())

    @Test fun cambiarTipoConservaPlazoYDescartaSoloElVinculoIncompatible() {
        val anexo = DocumentoFormUiState(tipo = "Anexo laboral", contratoId = 8, fechaLimite = inicio)
        assertEquals(8, anexo.cambiarTipo("Anexo laboral").contratoId)
        val otro = anexo.cambiarTipo("").cambiarTipo("Certificado")
        assertEquals(inicio, otro.fechaLimite)
        assertNull(otro.contratoId)
    }

    @Test fun avisosDePlazoSeGeneranUnaVezPorHito() {
        val hitos = listOf(30L, 15L, 7L, 1L, 0L, -1L)
        val registro = doc(30)
        val avisos = (31L downTo -5L).mapNotNull { dias ->
            avisoPlazo(registro, hoy.plusDays(30 - dias))?.let { dias to it.identidad }
        }
        assertEquals(hitos, avisos.map { it.first })
        assertEquals(hitos.size, avisos.map { it.second }.distinct().size)
        assertEquals(avisos.first().second, avisoPlazo(registro, hoy)?.identidad)
        assertNull(avisoPlazo(registro.copy(deletedAt = 100), hoy))
        assertNull(avisoPlazo(registro.also { it.soloEstado = true }, hoy))
    }

    @Test fun marcarUnAvisoNoOcultaOtrosDelMismoDocumento() {
        val uno = AvisoDocumental("pendiente-1", 810, "Revisar", 1)
        val otro = AvisoDocumental("plazo-1", 810, "Vence hoy", 1)
        val lectura = LecturaAvisos(100, setOf(uno.identidad))
        assertFalse(lectura.pendiente(uno))
        assertTrue(lectura.pendiente(otro))
        assertTrue(lectura.pendiente(uno.copy(fecha = 812)))
        assertFalse(lectura.pendiente(uno.copy(fecha = 99)))
    }

    @Test fun calendarioRespetaMesYVisibilidadInclusoMasAllaDe30Dias() {
        val enero = doc(42)
        val documentos = listOf(doc(-14), doc(16), doc(17), enero, doc(1).also { it.soloEstado = true },
            doc(4).copy(deletedAt = 2L), doc(0).copy(fechaLimite = null))
        assertEquals(listOf(doc(-14), doc(16)), documentosDelMes(documentos, inicio, fin))
        assertEquals(listOf(doc(17), enero), documentosDelMes(documentos, fin, fin + 31))
    }

    @Test fun informeOmitePapeleraLicenciasYAntecedentesRestringidos() {
        val visible = doc(9)
        val conjunto = listOf(visible, doc(1).copy(antecedenteSensible = true),
            doc(2).copy(tipo = "Licencia médica"), doc(3).copy(deletedAt = 4L), doc(5).also { it.soloEstado = true })
        assertEquals(listOf(visible), registrosInforme(conjunto))
    }

    @Test fun mensajeDeInvitacionDistingueMotivosConocidos() {
        assertTrue(mensajeInvitacion("La invitación venció.")!!.contains("venció"))
        assertTrue(mensajeInvitacion("La invitación ya ocupó todos sus cupos.")!!.contains("otra cuenta"))
        assertTrue(mensajeInvitacion("La invitación no corresponde a esta sala.")!!.contains("sala"))
        assertNull(mensajeInvitacion("Respuesta inesperada"))
    }

    @Test fun cantidadYTamanoDeAdjuntosSonLimitesInclusivos() {
        val maximo = 8L * 1024 * 1024
        assertFalse(ConsumoAdjuntos(8, maximo, false).excedido)
        assertTrue(ConsumoAdjuntos(8, maximo + 1, false).excedido)
        assertTrue(ConsumoAdjuntos(9, 1, false).excedido)
    }
}
