package cl.duoc.cmqsalud.model

data class AvisoDocumental(val clave: String, val fecha: Long, val mensaje: String, val documentoId: Int? = null)
