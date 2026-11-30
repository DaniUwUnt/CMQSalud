package cl.duoc.cmqsalud.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.duoc.cmqsalud.data.FuenteDocumental
import cl.duoc.cmqsalud.data.BorradoresDocumento
import cl.duoc.cmqsalud.data.avisosDocumentales
import cl.duoc.cmqsalud.data.DocumentoEnLineaRepository
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.AdjuntoDocumento
import cl.duoc.cmqsalud.model.CambioDocumento
import cl.duoc.cmqsalud.model.DocumentoFormUiState
import cl.duoc.cmqsalud.model.GestionDocumento
import cl.duoc.cmqsalud.model.ReglasRevision
import cl.duoc.cmqsalud.model.TipoDocumental
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

class DocumentoViewModel(private val repository: FuenteDocumental) : ViewModel() {
    internal val fuenteEnLinea get() = repository as? DocumentoEnLineaRepository
    private val _formState = MutableStateFlow(DocumentoFormUiState())
    val formState: StateFlow<DocumentoFormUiState> = _formState.asStateFlow()
    private var borradores: BorradoresDocumento? = null
    private var claveBorrador: String? = null
    private var operacionBorrador: String? = null
    private var formularioActual = 0

    val documentos = repository.observarTodos()
    val seguimiento = repository.observarSeguimiento()
    val decisionesDocumento = repository.observarDecisionesDocumento()
    val documentosPorRevisar = repository.observarDocumentosPorRevisar()
    val titularesDeCarga get() = repository.titularesDeCarga()
    val tiposDeCarga get() = repository.tiposDeCarga()
    fun puedeSolicitar(documento: Documento) = repository.puedeSolicitar(documento)
    fun puedeRevisar(documento: Documento) = repository.puedeRevisar(documento)
    fun puedeRetirar(documento: Documento) = repository.puedeRetirar(documento)
    suspend fun abrirAdjunto(archivo: AdjuntoDocumento) = repository.abrirAdjunto(archivo)

    fun avisosDocumentales(usuarioId: String) = repository.avisosDocumentales(usuarioId)
    val movimientos = repository.observarMovimientos()

    private fun modificarFormulario(cambiar: (DocumentoFormUiState) -> DocumentoFormUiState) {
        val anterior = _formState.value
        if (anterior.guardando || anterior.guardadoExitoso) return
        val siguiente = cambiar(anterior)
        if (siguiente == anterior) return
        val clave = claveBorrador
        val almacen = borradores
        if (anterior.editarId == null && clave != null && almacen != null) {
            val operacion = UUID.randomUUID().toString()
            almacen.guardar(clave, siguiente, operacion)
            operacionBorrador = operacion
            _formState.value = siguiente.copy(borradorGuardado = true)
        } else {
            _formState.value = siguiente
        }
    }

    fun onNombreChange(valor: String) = modificarFormulario {
        it.copy(nombre = valor, errores = it.errores.copy(nombre = null), guardadoExitoso = false)
    }

    fun onDescripcionChange(valor: String) = modificarFormulario {
        it.copy(descripcion = valor.take(500), guardadoExitoso = false)
    }

    fun onTitularChange(id: String) = modificarFormulario {
        val titular = titularesDeCarga.firstOrNull { candidato -> candidato.id == id }
        it.copy(titularId = titular?.id, funcionario = titular?.nombre.orEmpty(),
            contratoId = it.contratoId.takeIf { _ -> titular?.id == it.titularId },
            errores = it.errores.copy(funcionario = null), guardadoExitoso = false)
    }

    fun onTipoChange(valor: String) = modificarFormulario {
        it.copy(tipo = valor, errores = it.errores.copy(tipo = null), guardadoExitoso = false,
            fechaLimite = it.fechaLimite.takeIf { _ -> valor == it.tipo },
            contratoId = it.contratoId.takeIf { _ -> valor == GestionDocumento.ANEXO })
    }

    fun onFechaLimiteChange(dia: Long?) = modificarFormulario { it.copy(fechaLimite = dia, errorGuardado = null) }

    fun onContratoChange(id: Int?) = modificarFormulario { it.copy(contratoId = id, errorGuardado = null) }

    fun onAntecedenteSensibleChange(marcado: Boolean) =
        modificarFormulario { it.copy(antecedenteSensible = marcado, errorGuardado = null) }

    fun agregarAdjuntos(adjuntos: List<AdjuntoDocumento>) = modificarFormulario {
        it.copy(adjuntos = (it.adjuntos + adjuntos).distinctBy(AdjuntoDocumento::uri),
            guardadoExitoso = false, errorGuardado = null)
    }

    fun quitarAdjunto(uri: String) = modificarFormulario {
        it.copy(adjuntos = it.adjuntos.filterNot { archivo -> archivo.uri == uri },
            guardadoExitoso = false, errorGuardado = null)
    }

    internal fun prepararNuevoRegistro(almacen: BorradoresDocumento, clave: String) {
        if (_formState.value.guardando && clave == claveBorrador) return
        formularioActual++
        borradores = almacen
        claveBorrador = clave
        val borrador = almacen.leer(clave)
        operacionBorrador = borrador?.operacion
        _formState.value = borrador?.formulario?.let {
            if (it.tipo == TipoDocumental.ANTECEDENTE_SENSIBLE.nombre) {
                it.copy(tipo = "", antecedenteSensible = true)
            } else it
        } ?: camposIniciales()
    }

    fun descartarBorrador() {
        if (_formState.value.guardando) return
        claveBorrador?.let { borradores?.quitar(it) }
        operacionBorrador = null
        _formState.value = camposIniciales()
    }

    private fun camposIniciales(): DocumentoFormUiState {
        val titular = titularesDeCarga.singleOrNull()
        return DocumentoFormUiState(titularId = titular?.id, funcionario = titular?.nombre.orEmpty(),
            tipo = tiposDeCarga.singleOrNull().orEmpty())
    }

    fun prepararEdicion(documento: Documento, reenvio: CambioDocumento? = null) {
        formularioActual++
        claveBorrador = null
        operacionBorrador = null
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
            adjuntos = propuesta?.archivos() ?: documento.archivos(),
            fechaLimite = if (propuesta != null) propuesta.fechaLimite else documento.fechaLimite,
            contratoId = if (propuesta != null) propuesta.contratoId else documento.contratoId,
            antecedenteSensible = documento.antecedenteSensible
        )
    }

    fun guardarDocumento() {
        val actual = _formState.value
        if (actual.guardando || actual.guardadoExitoso) return
        val errores = actual.erroresRegistro()
        _formState.update { it.copy(errores = errores, guardadoExitoso = false, errorGuardado = null) }
        if (errores.hayErrores()) return

        val formulario = formularioActual
        val almacen = borradores
        val clave = claveBorrador.takeIf { actual.editarId == null }
        val operacion = if (actual.editarId == null) operacionBorrador ?: UUID.randomUUID().toString() else null
        operacionBorrador = operacion
        _formState.update { it.copy(guardando = true) }
        viewModelScope.launch {
            try {
                if (clave != null && almacen != null && operacion != null) {
                    val enDisco = withContext(Dispatchers.IO) { almacen.guardar(clave, actual, operacion, enDisco = true) }
                    check(enDisco) { "No se pudo conservar el borrador en el dispositivo." }
                }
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
                    titularId = actual.titularId,
                    fechaLimite = actual.fechaLimite, contratoId = actual.contratoId,
                    antecedenteSensible = actual.antecedenteSensible
                )
                val idGuardado = if (actual.editarId == null) {
                    repository.guardar(documento, operacion).toInt()
                } else {
                    if (!repository.actualizar(documento, actual.reenvioId)) error("El documento ya no existe")
                    actual.editarId
                }
                if (clave != null) almacen?.quitar(clave, operacion)
                if (formulario != formularioActual) return@launch
                _formState.update {
                    it.copy(
                        editarId = idGuardado,
                        fechaOriginal = documento.fechaCarga,
                        guardando = false,
                        guardadoExitoso = true,
                        borradorGuardado = false
                    )
                }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                if (formulario != formularioActual) return@launch
                val mensaje = if (error is IllegalStateException || error is IllegalArgumentException)
                    error.message else null
                _formState.update { it.copy(guardando = false, borradorGuardado = clave != null || it.borradorGuardado,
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

    fun eliminarDocumento(documento: Documento, motivo: String, onResultado: (Boolean) -> Unit) {
        viewModelScope.launch {
            val resultado = runCatching { repository.eliminar(documento, motivo) }.isSuccess
            onResultado(resultado)
        }
    }

}
