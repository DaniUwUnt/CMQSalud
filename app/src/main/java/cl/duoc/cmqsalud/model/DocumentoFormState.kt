package cl.duoc.cmqsalud.model

data class DocumentoFormErrors(
    val nombre: String? = null,
    val funcionario: String? = null,
    val tipo: String? = null
) {
    fun hayErrores(): Boolean = nombre != null || funcionario != null || tipo != null
}

data class DocumentoFormUiState(
    val editarId: Int? = null,
    val fechaOriginal: Long? = null,
    val fechaVersion: Long? = null,
    val titularId: String? = null,
    val reenvioId: Long? = null,
    val nombre: String = "",
    val descripcion: String = "",
    val funcionario: String = "",
    val tipo: String = "",
    val estado: String = "Pendiente",
    val adjuntos: List<AdjuntoDocumento> = emptyList(),
    val fechaLimite: Long? = null,
    val contratoId: Int? = null,
    val borradorGuardado: Boolean = false,
    val errores: DocumentoFormErrors = DocumentoFormErrors(),
    val guardando: Boolean = false,
    val guardadoExitoso: Boolean = false,
    val errorGuardado: String? = null,
    val antecedenteSensible: Boolean = false
) {
    // Una recarga del catálogo puede vaciar el tipo momentáneamente.
    fun cambiarTipo(nuevo: String) = copy(
        tipo = nuevo, errores = errores.copy(tipo = null), guardadoExitoso = false,
        contratoId = contratoId.takeIf { nuevo == GestionDocumento.ANEXO }
    )

    fun erroresRegistro() = DocumentoFormErrors(
        nombre = when {
            nombre.isBlank() -> "El nombre del documento es obligatorio"
            nombre.trim().length < 3 -> "Ingresa al menos 3 caracteres"
            else -> null
        },
        funcionario = if (titularId == null) "Selecciona al funcionario asociado." else null,
        tipo = if (tipo.isBlank()) "Selecciona un tipo de documento." else null
    )
}
