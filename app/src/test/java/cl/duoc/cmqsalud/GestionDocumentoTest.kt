package cl.duoc.cmqsalud

import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.GestionDocumento
import cl.duoc.cmqsalud.model.ReglasRevision
import cl.duoc.cmqsalud.model.TipoDocumental
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.LocalDate

class GestionDocumentoTest {
    private val hoy = LocalDate.of(2026, 11, 29).toEpochDay()

    @Test
    fun incluyeVencidosYProximosTreintaDiasDeDistintosTiposYEstados() {
        val documentos = listOf(
            documento("Anexo vencido", hoy - 20, GestionDocumento.ANEXO),
            documento("Certificado en 30 días", hoy + 30, "Certificado").copy(estado = ReglasRevision.PENDIENTE),
            documento("Fuera del plazo", hoy + 31),
            documento("Contrato mañana", hoy + 1),
            documento("Permiso hoy", hoy, GestionDocumento.PERMISO),
            documento("Licencia con acceso completo", hoy + 2, "Licencia médica"),
            documento("Licencia de solo estado", hoy + 2, "Licencia médica").also { it.soloEstado = true },
            documento("En papelera", hoy + 3).copy(deletedAt = 10L),
            documento("Sin fecha", null)
        )

        val plazos = GestionDocumento.documentosEnPlazos(documentos, hoy)

        assertEquals(listOf("Permiso hoy", "Contrato mañana", "Licencia con acceso completo",
            "Certificado en 30 días", "Anexo vencido"), plazos.map { it.nombre })
    }

    @Test
    fun todoTipoRegistrableAdmiteFechaEnElFormularioYEnElGuardado() {
        TipoDocumental.registrables.forEach { tipo ->
            assertNotNull(GestionDocumento.tituloPlazo(tipo.nombre))
            GestionDocumento(fechaLimite = hoy).validar(tipo.nombre)
        }
    }

    @Test
    fun describeLosDiasQueQuedanParaVencer() {
        assertEquals("Vence en 30 días · 29/12/2026", GestionDocumento.estadoPlazo(hoy + 30, hoy))
        assertEquals("Vence en 1 día · 30/11/2026", GestionDocumento.estadoPlazo(hoy + 1, hoy))
        assertEquals("Vence hoy", GestionDocumento.estadoPlazo(hoy, hoy))
        assertEquals("Vencido · 28/11/2026 · hace 1 día", GestionDocumento.estadoPlazo(hoy - 1, hoy))
    }

    private fun documento(nombre: String, fecha: Long?, tipo: String = GestionDocumento.CONTRATO) = Documento(
        nombre = nombre,
        tipo = tipo,
        funcionario = "Titular de prueba",
        estado = ReglasRevision.APROBADO,
        fechaLimite = fecha
    )
}
