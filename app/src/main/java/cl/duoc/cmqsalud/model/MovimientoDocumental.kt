package cl.duoc.cmqsalud.model

data class MovimientoDocumental(
    val id: Long,
    val documentoId: Int,
    val nombre: String,
    val tipo: String,
    val accion: String,
    val fecha: Long,
    val disponible: Boolean
) {
    val mensaje: String
        get() = when (accion) {
            "ELIMINACIÓN" -> "Documento enviado a papelera · $tipo"
            "RESTAURACIÓN" -> "Documento restaurado · $tipo"
            "PURGA MANUAL", "PURGA AUTOMÁTICA" -> "Eliminación definitiva · $tipo"
            "RECTIFICACIÓN" -> "Decisión rectificada · $tipo"
            "REVISIÓN" -> "Revisión registrada · $tipo"
            else -> "Movimiento documental · $tipo"
        }

    companion object {
        val accionesDePapelera = setOf("ELIMINACIÓN", "RESTAURACIÓN", "PURGA MANUAL", "PURGA AUTOMÁTICA")
        val accionesDeRevision = setOf("REVISIÓN", "RECTIFICACIÓN")
    }
}
