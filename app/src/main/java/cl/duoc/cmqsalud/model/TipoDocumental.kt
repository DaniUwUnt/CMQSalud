package cl.duoc.cmqsalud.model

/** Códigos del catálogo y etiquetas que ya se guardan con los documentos locales. */
enum class TipoDocumental(val nombre: String, val sensible: Boolean = false) {
    CONTRATO("Contrato"),
    ANEXO_LABORAL("Anexo laboral"),
    CERTIFICADO("Certificado"),
    PERMISO("Permiso"),
    LICENCIA_MEDICA("Licencia médica", sensible = true),
    ANTECEDENTE_SENSIBLE("Antecedente personal sensible", sensible = true);

    companion object {
        val registrables = entries.filter { it != ANTECEDENTE_SENSIBLE }

        fun esSensible(tipo: String, marcado: Boolean = false): Boolean =
            marcado || (entries.firstOrNull { it.nombre == tipo }?.sensible ?: true)
    }
}

data class OpcionTipoDocumental(
    val tipo: TipoDocumental,
    val descripcion: String? = null
)
