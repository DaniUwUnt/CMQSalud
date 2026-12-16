package cl.duoc.cmqsalud.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.duoc.cmqsalud.data.AdjuntoUtils
import cl.duoc.cmqsalud.model.DocumentoFormUiState
import cl.duoc.cmqsalud.model.AdjuntoDocumento
import cl.duoc.cmqsalud.model.GestionDocumento
import cl.duoc.cmqsalud.model.TipoDocumental
import cl.duoc.cmqsalud.ui.components.AppHeader
import cl.duoc.cmqsalud.ui.components.BotonPrincipal
import cl.duoc.cmqsalud.ui.components.CampoFormulario
import cl.duoc.cmqsalud.ui.components.CamposGestionDocumento
import cl.duoc.cmqsalud.ui.components.ListaComprobacionDocumento
import cl.duoc.cmqsalud.ui.components.TipoDocumentoSelector
import cl.duoc.cmqsalud.ui.components.MiniaturaAdjunto
import cl.duoc.cmqsalud.viewmodel.CatalogoUiState
import cl.duoc.cmqsalud.viewmodel.CatalogoViewModel
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** La misma pantalla sirve para RF03 registrar y para editar un documento existente. */
@Composable
fun RegistroDocumentoScreen(
    viewModel: DocumentoViewModel,
    onVolver: () -> Unit,
    documentoId: Int? = null,
    reenvioId: Long? = null,
    catalogoViewModel: CatalogoViewModel? = null
) {
    val state by viewModel.formState.collectAsStateWithLifecycle()
    if (documentoId != null) {
        val documento by remember(documentoId) { viewModel.documentoPorId(documentoId) }
            .collectAsStateWithLifecycle(initialValue = null)
        val cambios by remember(documentoId) { viewModel.cambiosPorDocumento(documentoId) }
            .collectAsStateWithLifecycle(initialValue = emptyList())
        val reenviar = reenvioId?.let { id -> cambios.firstOrNull { it.id == id } }
        val actual = documento
        LaunchedEffect(documentoId, actual?.id, reenviar?.id) {
            if (actual != null && viewModel.puedeSolicitar(actual) && (reenvioId == null || reenviar != null)) {
                viewModel.prepararEdicion(actual, reenviar)
            }
        }
        if (actual == null || !viewModel.puedeSolicitar(actual) ||
            state.editarId != documentoId || state.reenvioId != reenvioId
        ) {
            Scaffold(topBar = { AppHeader(titulo = "Solicitar corrección") }) { padding ->
                Column(Modifier.padding(padding).padding(20.dp)) {
                    Text("El documento o la solicitud no está disponible para editar.")
                    TextButton(onClick = onVolver) { Text("Volver al detalle") }
                }
            }
        } else {
            FormularioDocumento(state, viewModel, onVolver, edicion = true)
        }
    } else {
        val catalogo = requireNotNull(catalogoViewModel)
        val estadoCatalogo by catalogo.uiState.collectAsStateWithLifecycle()
        LaunchedEffect(catalogo) { catalogo.cargar() }
        FormularioDocumento(
            state, viewModel, onVolver, edicion = false,
            estadoCatalogo = estadoCatalogo
        )
    }
}

@Composable
private fun FormularioDocumento(
    state: DocumentoFormUiState,
    viewModel: DocumentoViewModel,
    onVolver: () -> Unit,
    edicion: Boolean,
    estadoCatalogo: CatalogoUiState? = null
) {
    val context = LocalContext.current
    val tiposPermitidos = if (edicion) emptyList() else viewModel.tiposDeCarga
    val tiposDisponibles = when (estadoCatalogo) {
        is CatalogoUiState.Datos -> estadoCatalogo.opciones
        is CatalogoUiState.Error -> estadoCatalogo.respaldo
        else -> emptyList()
    }.filter { it.tipo.nombre in tiposPermitidos }
    val tipoDisponible = tiposDisponibles.any { it.tipo.nombre == state.tipo }
    LaunchedEffect(estadoCatalogo, tiposDisponibles, state.tipo) {
        if (!edicion && (estadoCatalogo is CatalogoUiState.Datos || estadoCatalogo is CatalogoUiState.Error) &&
            tiposPermitidos.isNotEmpty() && state.tipo.isNotBlank() && !tipoDisponible
        ) {
            viewModel.onTipoChange("")
        }
    }
    // La confirmación se muestra centrada, independientemente del scroll del formulario.
    // La navegación ocurre después de que la fuente documental confirma el guardado.
    LaunchedEffect(state.guardadoExitoso) {
        if (state.guardadoExitoso) {
            delay(1900L)
            onVolver()
        }
    }
    var rutaPendiente by rememberSaveable { mutableStateOf<String?>(null) }
    var errorAdjunto by remember { mutableStateOf<String?>(null) }
    var elegirTitular by remember { mutableStateOf(false) }
    var copiando by remember { mutableStateOf(false) }
    var confirmarDescarte by rememberSaveable { mutableStateOf(false) }
    val ambito = rememberCoroutineScope()
    val documentos by viewModel.documentos.collectAsStateWithLifecycle(initialValue = emptyList())
    val contratos = if (state.tipo == GestionDocumento.ANEXO && state.titularId != null) {
        documentos.filter { it.titularId == state.titularId && it.tipo == GestionDocumento.CONTRATO && !it.soloEstado }
    } else emptyList()

    val enLinea = viewModel.fuenteEnLinea != null
    val consumo by recordarConsumo(state.adjuntos, enLinea)
    var vistaPrevia by rememberSaveable { mutableStateOf(false) }
    if (vistaPrevia) VistaPreviaDocumento(state, viewModel) { vistaPrevia = false }

    val selectorArchivo = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            copiando = true
            errorAdjunto = null
            ambito.launch {
                try {
                    val seleccionados = withContext(Dispatchers.IO) {
                        uris.distinct().mapNotNull { uri ->
                            val nombre = AdjuntoUtils.nombre(context, uri)
                            try {
                                AdjuntoDocumento(AdjuntoUtils.conservar(context, uri.toString(), nombre), nombre)
                            } catch (cancelacion: CancellationException) {
                                throw cancelacion
                            } catch (_: Exception) {
                                null
                            }
                        }
                    }
                    viewModel.agregarAdjuntos(seleccionados)
                    if (seleccionados.size < uris.distinct().size) errorAdjunto = "No se pudieron copiar todos los archivos."
                } finally {
                    copiando = false
                }
            }
        }
    }

    // TakePicture escribe la foto completa en la URI segura entregada mediante FileProvider.
    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { exito ->
        val ruta = rutaPendiente
        rutaPendiente = null
        if (ruta != null) {
            val archivo = File(ruta)
            if (exito && archivo.exists() && archivo.length() > 0L) {
                viewModel.agregarAdjuntos(listOf(AdjuntoDocumento(Uri.fromFile(archivo).toString(), archivo.name)))
                errorAdjunto = null
            } else {
                archivo.delete()
                if (exito) errorAdjunto = "La cámara no devolvió una fotografía válida."
            }
        }
    }

    Scaffold(
        topBar = {
            AppHeader(
                titulo = if (edicion) "Solicitar corrección" else "Registrar documento",
                subtitulo = when {
                    edicion -> "Revisión del documento"
                    viewModel.fuenteEnLinea != null -> "Registro en línea · Datos ficticios"
                    else -> "Documento laboral · Datos ficticios"
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                "Datos del documento",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )
            CampoFormulario(
                valor = state.nombre,
                etiqueta = "Nombre del documento",
                error = state.errores.nombre,
                onChange = viewModel::onNombreChange
            )
            OutlinedTextField(
                value = state.descripcion,
                onValueChange = viewModel::onDescripcionChange,
                label = { Text("Descripción (opcional)") },
                supportingText = { Text("Observaciones breves · máximo 500 caracteres (${state.descripcion.length}/500)") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4
            )
            if (edicion && state.titularId != null) {
                Text("Funcionario: ${state.funcionario}")
            } else {
                OutlinedButton(onClick = { elegirTitular = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(state.funcionario.ifBlank { "Seleccionar funcionario" })
                }
                state.errores.funcionario?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            if (edicion) Text("Tipo de documento: ${state.tipo}")
            else if (estadoCatalogo != null) {
                TipoDocumentoSelector(
                    estado = estadoCatalogo,
                    seleccionado = state.tipo,
                    error = state.errores.tipo,
                    opciones = tiposDisponibles,
                    onSeleccionar = viewModel::onTipoChange
                )
            }
            val puedeMarcar = TipoDocumental.LICENCIA_MEDICA.nombre in tiposPermitidos
            val licencia = state.tipo == TipoDocumental.LICENCIA_MEDICA.nombre
            if (!edicion && (puedeMarcar || state.antecedenteSensible)) {
                val marcado = state.antecedenteSensible || licencia
                val habilitado = puedeMarcar && !licencia && !state.guardando
                Row(
                    Modifier.fillMaxWidth().toggleable(
                        value = marcado, enabled = habilitado, role = Role.Checkbox,
                        onValueChange = viewModel::onAntecedenteSensibleChange
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = marcado, onCheckedChange = null, enabled = habilitado,
                        modifier = Modifier.padding(12.dp))
                    Text("Antecedente personal sensible")
                }
            } else if (edicion && TipoDocumental.esSensible(state.tipo, state.antecedenteSensible)) {
                Text("Acceso restringido", style = MaterialTheme.typography.labelLarge)
            }
            CamposGestionDocumento(state, contratos, viewModel::onFechaLimiteChange, viewModel::onContratoChange)

            if (elegirTitular) {
                androidx.compose.material3.AlertDialog(onDismissRequest = { elegirTitular = false },
                    title = { Text("Seleccionar funcionario") },
                    text = {
                        Column(Modifier.heightIn(max = 340.dp)) {
                            var consulta by rememberSaveable { mutableStateOf("") }
                            val filtro = cl.duoc.cmqsalud.model.FiltroSeguimiento(consulta, null, null)
                            val disponibles = viewModel.titularesDeCarga.filter { filtro.coincideNombre(it.nombre, it.unidad) }
                            OutlinedTextField(consulta, { consulta = it }, label = { Text("Nombre o unidad") },
                                singleLine = true, modifier = Modifier.fillMaxWidth())
                            if (disponibles.isEmpty()) Text(if (consulta.isBlank()) "No hay funcionarios habilitados en tu ámbito."
                                else "No se encontraron coincidencias.")
                            androidx.compose.foundation.lazy.LazyColumn {
                                items(disponibles.size) { indice ->
                                    val usuario = disponibles[indice]
                                    TextButton(onClick = {
                                        viewModel.onTitularChange(usuario.id)
                                        elegirTitular = false
                                    }, modifier = Modifier.fillMaxWidth()) {
                                        Text(usuario.nombre + if (usuario.unidad.isBlank()) "" else " · ${usuario.unidad}")
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { elegirTitular = false }) { Text("Cerrar") } }
                )
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Adjuntos (${state.adjuntos.size})", style = MaterialTheme.typography.titleMedium)
                    if (enLinea) MedidorAdjuntos(consumo)
                    Text(
                        "Añade fotos de cámara, imágenes y archivos PDF como evidencia.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            enabled = !state.guardando && !copiando,
                            onClick = {
                                try {
                                    val archivo = AdjuntoUtils.crearArchivoFoto(context)
                                    rutaPendiente = archivo.absolutePath
                                    camara.launch(AdjuntoUtils.uriCamara(context, archivo))
                                } catch (_: Exception) {
                                    rutaPendiente = null
                                    errorAdjunto = "No se pudo abrir la cámara en este dispositivo."
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null)
                            Text(" Cámara")
                        }
                        OutlinedButton(
                            enabled = !state.guardando && !copiando,
                            onClick = { selectorArchivo.launch(arrayOf("application/pdf", "image/*")) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null)
                            Text(" Archivos")
                        }
                    }
                    state.adjuntos.forEach { archivo ->
                        key(archivo.uri) {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MiniaturaAdjunto(archivo)
                                Text(archivo.nombre, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                TextButton(enabled = !state.guardando, onClick = { viewModel.quitarAdjunto(archivo.uri) }) {
                                    Text("Quitar")
                                }
                            }
                        }
                    }
                    errorAdjunto?.let {
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                    if (copiando) Text("Preparando archivos…", style = MaterialTheme.typography.bodySmall)
                }
            }

            ListaComprobacionDocumento(state)
            OutlinedButton(onClick = { vistaPrevia = true }, modifier = Modifier.fillMaxWidth(),
                enabled = !copiando && !state.guardando && !state.guardadoExitoso) { Text("Vista previa") }
            BotonPrincipal(
                texto = when {
                    state.guardando -> "Guardando..."
                    edicion -> "Enviar corrección a revisión"
                    else -> "Guardar documento"
                },
                onClick = viewModel::guardarDocumento,
                enabled = !state.guardando && !state.guardadoExitoso && !copiando &&
                    (!enLinea || consumo?.excedido == false) &&
                    (edicion || (tiposDisponibles.isNotEmpty() && (state.tipo.isBlank() || tipoDisponible)))
            )
            state.errorGuardado?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            if (!edicion && state.borradorGuardado && !state.guardando && !state.guardadoExitoso) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Borrador guardado", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(enabled = !copiando, onClick = { confirmarDescarte = true }) { Text("Descartar") }
                }
            }
            OutlinedButton(
                onClick = onVolver,
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.guardando && !state.guardadoExitoso
            ) {
                Text(if (edicion) "Volver al detalle" else "Volver al listado")
            }
        }
    }
    if (confirmarDescarte) {
        AlertDialog(
            onDismissRequest = { confirmarDescarte = false },
            title = { Text("¿Descartar borrador?") },
            text = { Text("Se borrará el borrador de este dispositivo.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.descartarBorrador()
                    confirmarDescarte = false
                }) { Text("Descartar borrador") }
            },
            dismissButton = { TextButton(onClick = { confirmarDescarte = false }) { Text("Cancelar") } }
        )
    }

    // Dialog usa una ventana superpuesta: no depende del desplazamiento del formulario.
    // No se puede cerrar accidentalmente antes del retorno automático.
    if (state.guardadoExitoso) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            )
        ) {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(280)) +
                    scaleIn(initialScale = 0.86f, animationSpec = tween(280))
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(64.dp)
                        )
                        Text(
                            text = if (edicion) "Corrección enviada" else "Documento registrado",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (edicion)
                                "La información vigente seguirá disponible durante la revisión."
                            else
                                "El documento quedó pendiente de revisión.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
