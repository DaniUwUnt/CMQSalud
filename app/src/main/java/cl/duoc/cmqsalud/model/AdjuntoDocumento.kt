package cl.duoc.cmqsalud.model

data class AdjuntoDocumento(val uri: String, val nombre: String)

internal fun adjuntosCompatibles(adjuntos: List<AdjuntoDocumento>, uri: String?, nombre: String?) =
    adjuntos.ifEmpty {
        uri?.takeIf(String::isNotBlank)?.let {
            listOf(AdjuntoDocumento(it, nombre?.takeIf(String::isNotBlank) ?: "Adjunto"))
        }.orEmpty()
    }
