package cl.duoc.cmqsalud.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.duoc.cmqsalud.data.DocumentoRepository
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.AdjuntoDocumento
import cl.duoc.cmqsalud.model.AvisoDocumental
import cl.duoc.cmqsalud.model.CambioDocumento
import cl.duoc.cmqsalud.model.DocumentoFormErrors
import cl.duoc.cmqsalud.model.DocumentoFormUiState
import cl.duoc.cmqsalud.model.ReglasRevision
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DocumentoViewModel(private val repository: DocumentoRepository) : ViewModel() {
    private val _formState = MutableStateFlow(DocumentoFormUiState())
    val formState: StateFlow<DocumentoFormUiState> = _formState.asStateFlow()

    val documentos = repository.observarTodos()
    val seguimiento = repository.observarSeguimiento()
    val decisionesDocumento = repository.observarDecisionesDocumento()
    val documentosPorRevisar = repository.observarDocumentosPorRevisar()
    val titularesDeCarga get() = repository.titularesDeCarga()
    val tiposDeCarga get() = repository.tiposDeCarga()
    fun puedeSolicitar(documento: Documento) = repository.puedeSolicitar(documento)
    fun puedeRevisar(documento: Documento) = repository.puedeRevisar(documento)
    fun puedeRetirar(documento: Documento) = repository.puedeRetirar(documento)

    fun avisosDocumentales(usuarioId: String) =
        combine(documentosPorRevisar, seguimiento, decisionesDocumento) { pendientes, correcciones, decisiones ->
            buildList {
                pendientes.filterNot { it.creadoPorId == usuarioId }.forEach { doc ->
                    add(AvisoDocumental("pendiente-${doc.id}", doc.fechaCarga, "${doc.tipo} pendiente de revisión"))
                }
                correcciones.forEach { (doc, cambio) ->
                    if (cambio.estado == ReglasRevision.PENDIENTE) {
                        if (cambio.solicitanteId != usuarioId && repository.puedeRevisar(doc)) {
                            add(AvisoDocumental("correccion-${cambio.id}", cambio.fechaSolicitud,
                                "Corrección de ${doc.tipo.lowercase()} pendiente de revisión"))
                        }
                    } else if (cambio.solicitanteId == usuarioId) {
                        cambio.fechaRevision?.let { fecha ->
                            val mensaje = if (cambio.estado == ReglasRevision.APROBADO) "Corrección aprobada"
                                else "Corrección rechazada"
                            add(AvisoDocumental("resultado-${cambio.id}-$fecha", fecha, mensaje))
                        }
                    }
                }
                decisiones.forEach { doc ->
                    doc.fechaRevision?.let { fecha ->
                        add(AvisoDocumental("decision-${doc.id}-$fecha", fecha, "Documento ${doc.estado.lowercase()}"))
                    }
                }
            }
        }

    fun onNombreChange(valor: String) = _formState.update {
        it.copy(nombre = valor, errores = it.errores.copy(nombre = null), guardadoExitoso = false)
    }

    fun onDescripcionChange(valor: String) = _formState.update {
        it.copy(descripcion = valor.take(500), guardadoExitoso = false)
    }

    fun onTitularChange(id: String) = _formState.update {
        val titular = titularesDeCarga.firstOrNull { candidato -> candidato.id == id }
        it.copy(titularId = titular?.id, funcionario = titular?.nombre.orEmpty(), errores = it.errores.copy(funcionario = null), guardadoExitoso = false)
    }

    fun onTipoChange(valor: String) = _formState.update {
        it.copy(tipo = valor, errores = it.errores.copy(tipo = null), guardadoExitoso = false)
    }

    fun agregarAdjuntos(adjuntos: List<AdjuntoDocumento>) = _formState.update {
        if (it.guardando) it
        else it.copy(adjuntos = (it.adjuntos + adjuntos).distinctBy(AdjuntoDocumento::uri),
            guardadoExitoso = false, errorGuardado = null)
    }

    fun quitarAdjunto(uri: String) = _formState.update {
        if (it.guardando) it
        else it.copy(adjuntos = it.adjuntos.filterNot { archivo -> archivo.uri == uri },
            guardadoExitoso = false, errorGuardado = null)
    }

    fun prepararNuevoRegistro() {
        val titular = titularesDeCarga.singleOrNull()
        _formState.value = DocumentoFormUiState(titularId = titular?.id, funcionario = titular?.nombre.orEmpty(),
            tipo = tiposDeCarga.singleOrNull().orEmpty())
    }

    fun prepararEdicion(documento: Documento, reenvio: CambioDocumento? = null) {
        val propuesta = reenvio?.propuesta
        _formState.value = DocumentoFormUiState(
            editarId = documento.id,
            fechaOriginal = documento.fechaCarga,
            fechaVersion = documento.fechaModificacion,
            titularId = documento.titularId ?: reenvio?.titularPropuestoId,
            reenvioId = reenvio?.id,
            nombre = propuesta?.nombre ?: documento.nombre,
            descripcion = propuesta?.descripcion ?: documento.descripcion,
            funcionario = documento.funcionario,
            tipo = documento.tipo,
            estado = documento.estado,
            adjuntos = propuesta?.archivos() ?: documento.archivos()
        )
    }

    fun guardarDocumento() {
        val actual = _formState.value
        if (actual.guardando || actual.guardadoExitoso) return
        val errores = validar(actual)
        _formState.update { it.copy(errores = errores, guardadoExitoso = false, errorGuardado = null) }
        if (errores.hayErrores()) return

        _formState.update { it.copy(guardando = true) }
        viewModelScope.launch {
            try {
                val documento = Documento(
                    id = actual.editarId ?: 0,
                    nombre = actual.nombre.trim(),
                    descripcion = actual.descripcion.trim(),
                    tipo = actual.tipo,
                    funcionario = actual.funcionario.trim(),
                    estado = actual.estado,
                    adjuntos = actual.adjuntos,
                    fechaCarga = actual.fechaOriginal ?: System.currentTimeMillis(),
                    fechaModificacion = actual.fechaVersion ?: 0,
                    titularId = actual.titularId
                )
                val idGuardado = if (actual.editarId == null) {
                    repository.guardar(documento).toInt()
                } else {
                    if (!repository.actualizar(documento, actual.reenvioId)) error("El documento ya no existe")
                    actual.editarId
                }
                _formState.update {
                    it.copy(
                        editarId = idGuardado,
                        fechaOriginal = documento.fechaCarga,
                        guardando = false,
                        guardadoExitoso = true
                    )
                }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                val mensaje = if (error is IllegalStateException || error is IllegalArgumentException)
                    error.message else null
                _formState.update { it.copy(guardando = false,
                    errorGuardado = mensaje ?: "No se pudieron guardar los datos. Intenta nuevamente.") }
            }
        }
    }

    fun revisarDocumento(id: Int, cambioId: Long?, nuevoEstado: String, observacion: String, onResultado: (String?) -> Unit) {
        val error = ReglasRevision.errorRevision(nuevoEstado, observacion)
        if (error != null) {
            onResultado(error)
            return
        }
        viewModelScope.launch {
            val resultado = runCatching { repository.revisar(id, cambioId, nuevoEstado, observacion) }
            onResultado(
                resultado.fold(
                    onSuccess = { if (it) null else "No se pudo revisar el documento." },
                    onFailure = { it.message ?: "No fue posible realizar la revisión." }
                )
            )
        }
    }

    fun documentoPorId(id: Int) = repository.observarPorId(id)
    fun rectificarDecision(documento: Documento, observacion: String, onResultado: (String?) -> Unit) {
        viewModelScope.launch {
            val resultado = runCatching {
                repository.rectificarDecision(documento.id, documento.estado, documento.fechaModificacion, observacion)
            }
            onResultado(resultado.fold(
                onSuccess = { if (it) null else "La decisión ya no está disponible para rectificar." },
                onFailure = { it.message ?: "No se pudo rectificar la decisión." }
            ))
        }
    }

    fun historialPorDocumento(id: Int) = repository.observarHistorial(id)
    fun cambiosPorDocumento(id: Int) = repository.observarCambios(id)
    val historialGlobal = repository.observarAuditoriaGlobal()
    val papelera = repository.observarPapelera()

    fun restaurarDocumento(id: Int, onResultado: (Boolean) -> Unit) {
        viewModelScope.launch {
            val correcto = runCatching { repository.restaurar(id) }.getOrDefault(false)
            onResultado(correcto)
        }
    }

    /** Borrado físico separado de la eliminación lógica, para mostrar CRUD en la defensa. */
    fun borrarDefinitivamente(id: Int, onResultado: (Boolean) -> Unit) {
        viewModelScope.launch {
            val correcto = runCatching { repository.borrarDefinitivamente(id) }.getOrDefault(false)
            onResultado(correcto)
        }
    }

    fun eliminarDocumento(documento: Documento, onResultado: (Boolean) -> Unit) {
        viewModelScope.launch {
            val resultado = runCatching { repository.eliminar(documento) }.isSuccess
            onResultado(resultado)
        }
    }

    private fun validar(state: DocumentoFormUiState) = DocumentoFormErrors(
        nombre = when {
            state.nombre.isBlank() -> "El nombre del documento es obligatorio"
            state.nombre.trim().length < 3 -> "Ingrese al menos 3 caracteres"
            else -> null
        },
        funcionario = if (state.titularId == null) "Selecciona al funcionario asociado." else null,
        tipo = if (state.tipo.isBlank()) "Debe seleccionar un tipo de documento" else null
    )
}
