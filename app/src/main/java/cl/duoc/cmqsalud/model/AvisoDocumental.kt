package cl.duoc.cmqsalud.model

data class AvisoDocumental(val clave: String, val fecha: Long, val mensaje: String, val documentoId: Int? = null) {
    val identidad get() = "$clave/$fecha"
}

data class LecturaAvisos(val anterioresHasta: Long = 0, val vistos: Set<String> = emptySet()) {
    fun pendiente(aviso: AvisoDocumental) = aviso.fecha > anterioresHasta && aviso.identidad !in vistos
}
