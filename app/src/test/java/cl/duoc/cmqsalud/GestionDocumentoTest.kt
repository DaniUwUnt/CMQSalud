package cl.duoc.cmqsalud

import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.GestionDocumento
import cl.duoc.cmqsalud.model.ReglasRevision
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class GestionDocumentoTest {
    private val hoy = LocalDate.of(2026, 11, 29).toEpochDay()

    @Test
    fun priorizaContratosVigentesEIncluyeElDiaTreinta() {
        val contratos = listOf(
            contrato("Vencido", hoy - 20),
            contrato("En 30 días", hoy + 30),
            contrato("Fuera del plazo", hoy + 31),
            contrato("Mañana", hoy + 1),
            contrato("Hoy", hoy),
            contrato("Pendiente", hoy + 3).copy(estado = ReglasRevision.PENDIENTE),
            contrato("Rechazado", hoy + 3).copy(estado = ReglasRevision.RECHAZADO),
            contrato("En papelera", hoy + 3).copy(deletedAt = 10L),
            contrato("Sin fecha", null),
            contrato("Permiso", hoy + 3).copy(tipo = GestionDocumento.PERMISO)
        )

        val plazos = GestionDocumento.contratosEnPlazos(contratos, hoy)

        assertEquals(listOf("Hoy", "Mañana", "En 30 días", "Vencido"), plazos.map { it.nombre })
    }

    @Test
    fun describeLosDiasQueQuedanParaVencer() {
        assertEquals("Vence en 30 días · 29/12/2026", GestionDocumento.estadoPlazo(hoy + 30, hoy))
        assertEquals("Vence en 1 día · 30/11/2026", GestionDocumento.estadoPlazo(hoy + 1, hoy))
        assertEquals("Vence hoy", GestionDocumento.estadoPlazo(hoy, hoy))
        assertEquals("Vencido", GestionDocumento.estadoPlazo(hoy - 1, hoy))
    }

    private fun contrato(nombre: String, fecha: Long?) = Documento(
        nombre = nombre,
        tipo = GestionDocumento.CONTRATO,
        funcionario = "Titular de prueba",
        estado = ReglasRevision.APROBADO,
        fechaLimite = fecha
    )
}
