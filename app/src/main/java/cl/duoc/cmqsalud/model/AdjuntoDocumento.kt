package cl.duoc.cmqsalud.model

data class AdjuntoDocumento(val uri: String, val nombre: String, val bytes: Long? = null)

internal fun adjuntosCompatibles(adjuntos: List<AdjuntoDocumento>, uri: String?, nombre: String?) =
    adjuntos.ifEmpty {
        uri?.takeIf(String::isNotBlank)?.let {
            listOf(AdjuntoDocumento(it, nombre?.takeIf(String::isNotBlank) ?: "Adjunto"))
        }.orEmpty()
    }
