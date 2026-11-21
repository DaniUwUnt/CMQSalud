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
    val errores: DocumentoFormErrors = DocumentoFormErrors(),
    val guardando: Boolean = false,
    val guardadoExitoso: Boolean = false,
    val errorGuardado: String? = null
)
