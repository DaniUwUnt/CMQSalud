package cl.duoc.cmqsalud.model

import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class GestionDocumento(val fechaLimite: Long? = null, val contratoId: Int? = null) {
    fun validar(tipo: String) {
        require(fechaLimite == null || (tituloPlazo(tipo) != null && fechaLimite in diasPermitidos)) {
            "Revisa la fecha del documento."
        }
        require(contratoId == null || (tipo == ANEXO && contratoId > 0)) {
            "Solo un anexo laboral admite un contrato vinculado."
        }
    }

    companion object {
        const val CONTRATO = "Contrato"
        const val ANEXO = "Anexo laboral"
        const val PERMISO = "Permiso"
        private val diasPermitidos = LocalDate.of(1900, 1, 1).toEpochDay()..LocalDate.of(2100, 12, 31).toEpochDay()
        private val formato = DateTimeFormatter.ofPattern("dd/MM/yyyy")

        fun tituloPlazo(tipo: String) = when (tipo) {
            PERMISO -> "Fecha límite de revisión"
            CONTRATO -> "Vencimiento del contrato"
            else -> null
        }

        fun mostrarFecha(dia: Long) = LocalDate.ofEpochDay(dia).format(formato)

        fun contratoEnPlazos(documento: Documento, hoy: Long) =
            documento.tipo == CONTRATO && documento.estado == ReglasRevision.APROBADO && documento.deletedAt == null &&
                documento.fechaLimite?.let { it <= hoy + 30 } == true

        fun estadoPlazo(dia: Long?, hoy: Long) = when {
            dia == null -> "Sin fecha límite"
            dia < hoy -> "Vencido"
            dia == hoy -> "Vence hoy"
            else -> "Vence el ${mostrarFecha(dia)}"
        }
    }
}
