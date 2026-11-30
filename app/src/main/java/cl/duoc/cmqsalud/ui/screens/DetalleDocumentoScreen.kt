package cl.duoc.cmqsalud.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.duoc.cmqsalud.data.AdjuntoUtils
import cl.duoc.cmqsalud.data.PapeleraRetencion
import cl.duoc.cmqsalud.model.ReglasRevision
import cl.duoc.cmqsalud.model.CambioDocumento
import cl.duoc.cmqsalud.model.AdjuntoDocumento
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.GestionDocumento
import cl.duoc.cmqsalud.ui.components.AppHeader
import cl.duoc.cmqsalud.ui.components.MiniaturaAdjunto
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DetalleDocumentoScreen(
    id: Int,
    viewModel: DocumentoViewModel,
    onVolver: () -> Unit,
    onEditar: (Long?) -> Unit,
    onDocumentoVinculado: (Int) -> Unit,
    usuarioId: String
) {
    val documento by remember(id) { viewModel.documentoPorId(id) }
        .collectAsStateWithLifecycle(initialValue = null)
    val historial by remember(id) { viewModel.historialPorDocumento(id) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val cambios by remember(id) { viewModel.cambiosPorDocumento(id) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val documentosDisponibles by viewModel.documentos.collectAsStateWithLifecycle(initialValue = emptyList())
    val pendiente = cambios.firstOrNull { it.estado == ReglasRevision.PENDIENTE }
    var versionesExpandidas by remember(id) { mutableStateOf(false) }
    var historialExpandido by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var mostrarConfirmacion by remember { mutableStateOf(false) }
    var motivoRetiro by remember(id) { mutableStateOf("") }
    var eliminando by remember { mutableStateOf(false) }
    var errorAlEliminar by remember { mutableStateOf<String?>(null) }
    var errorAlAbrir by remember { mutableStateOf<String?>(null) }
    var uriParaExportar by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val exportarPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destino ->
        val origen = documento?.takeUnless { it.soloEstado }?.archivos()?.firstOrNull { it.uri == uriParaExportar }
        uriParaExportar = null
        if (origen != null && destino != null) {
            scope.launch {
                val guardado = withContext(Dispatchers.IO) {
                    runCatching {
                        val resolutor = context.contentResolver
                        requireNotNull(resolutor.openInputStream(viewModel.abrirAdjunto(origen))).use { entrada ->
                            requireNotNull(resolutor.openOutputStream(destino, "w")).use { salida ->
                                entrada.copyTo(salida)
                            }
                        }
                    }.isSuccess
                }
                errorAlAbrir = if (guardado) "Copia PDF guardada." else "No se pudo guardar la copia."
            }
        }
    }
    var observacionNueva by remember(id) { mutableStateOf("") }
    var revisando by remember { mutableStateOf(false) }
    var resultadoRevision by remember { mutableStateOf<String?>(null) }
    var decisionParaRectificar by remember(id) { mutableStateOf<Documento?>(null) }

    val abrirAdjunto: (AdjuntoDocumento) -> Unit = {
        scope.launch {
            try {
                errorAlAbrir = AdjuntoUtils.abrir(context, viewModel.abrirAdjunto(it).toString(), it.nombre)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                errorAlAbrir = error.message ?: "No se pudo abrir el adjunto."
            }
        }
    }

    Scaffold(topBar = { AppHeader(titulo = "Detalle del documento", subtitulo = "Consulta y acciones") }) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (documento == null) {
                Text("El documento no está disponible en tu ámbito.")
            } else {
                val actual = documento!!
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(if (actual.soloEstado) "Estado de licencia"
                            else if (actual.estado == ReglasRevision.APROBADO) "Versión vigente" else "Documento registrado",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(actual.nombre, style = MaterialTheme.typography.headlineSmall)
                        if (actual.descripcion.isNotBlank()) Text("Descripción: ${actual.descripcion}")
                        Text("Tipo: ${actual.tipo}")
                        Text("Funcionario: ${actual.funcionario}")
                        Text("Estado: ${actual.estado}")
                        if (!actual.soloEstado) {
                            if (actual.esSensible()) Text("Acceso restringido", style = MaterialTheme.typography.labelLarge)
                            if (actual.revisadoPor != null) {
                                Text("Revisado por: ${actual.revisadoPor}")
                                actual.fechaRevision?.let { Text("Revisión: ${formatearFecha(it)}") }
                            }
                            if (actual.observacionRevision.isNotBlank()) {
                                Text("Observación de revisión: ${actual.observacionRevision}")
                            }
                            Text("Fecha de creación: ${formatearFecha(actual.fechaCarga)}")
                            Text("Última modificación: ${formatearFecha(actual.fechaModificacion)}")
                            actual.fechaLimite?.let { dia ->
                                val titulo = GestionDocumento.tituloPlazo(actual.tipo) ?: "Plazo"
                                Text("$titulo · ${GestionDocumento.mostrarFecha(dia)}")
                            }
                            if (actual.archivos().isEmpty()) Text("Sin adjuntos")
                        }
                    }
                }
                if (!actual.soloEstado && actual.tipo == GestionDocumento.CONTRATO) {
                    val anexos = documentosDisponibles.filter {
                        it.tipo == GestionDocumento.ANEXO && it.contratoId == actual.id &&
                            it.titularId == actual.titularId && !it.soloEstado
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Anexos vinculados", style = MaterialTheme.typography.titleMedium)
                            if (anexos.isEmpty()) Text("Este contrato no tiene anexos disponibles.")
                            anexos.forEach { anexo ->
                                TextButton(onClick = { onDocumentoVinculado(anexo.id) }) {
                                    Text("${anexo.nombre} · ${anexo.estado}")
                                }
                            }
                        }
                    }
                } else if (!actual.soloEstado && actual.tipo == GestionDocumento.ANEXO && actual.contratoId != null) {
                    val contrato = documentosDisponibles.firstOrNull {
                        it.id == actual.contratoId && it.tipo == GestionDocumento.CONTRATO &&
                            it.titularId == actual.titularId && !it.soloEstado
                    }
                    if (contrato != null) OutlinedButton(onClick = { onDocumentoVinculado(contrato.id) },
                        modifier = Modifier.fillMaxWidth()) { Text("Ver contrato · ${contrato.nombre}") }
                    else Text("El contrato vinculado no está disponible.")
                }
                val archivos = actual.archivos()
                if (!actual.soloEstado && archivos.isNotEmpty()) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Adjuntos (${archivos.size})", style = MaterialTheme.typography.titleMedium)
                            ListaAdjuntosDetalle(archivos, abrirAdjunto, onExportarPdf = {
                                uriParaExportar = it.uri
                                exportarPdf.launch(if (it.nombre.endsWith(".pdf", true)) it.nombre else "${it.nombre}.pdf")
                            })
                        }
                    }
                }
                pendiente?.let {
                    TarjetaVersion(it, esPendiente = true, onAbrir = abrirAdjunto)
                }
                val puedeRevisar = viewModel.puedeRevisar(actual)
                if (puedeRevisar &&
                    (pendiente != null || actual.estado == ReglasRevision.PENDIENTE)) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(if (pendiente == null) "Resolver documento" else "Resolver corrección",
                                style = MaterialTheme.typography.titleMedium)
                            if (pendiente != null) {
                                Text("Al aprobar se publica la corrección. Al rechazar se conserva la versión vigente.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedTextField(
                                value = observacionNueva,
                                onValueChange = { observacionNueva = it.take(500); resultadoRevision = null },
                                label = { Text("Observación de revisión") },
                                supportingText = { Text("Opcional al aprobar; obligatoria al rechazar (${observacionNueva.length}/500)") },
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 2,
                                maxLines = 4,
                                enabled = !revisando
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        revisando = true
                                        resultadoRevision = null
                                        viewModel.revisarDocumento(actual.id, pendiente?.id, ReglasRevision.APROBADO, observacionNueva) { error ->
                                            revisando = false
                                            resultadoRevision = error ?: "Revisión aprobada y registrada en auditoría."
                                            if (error == null) observacionNueva = ""
                                        }
                                    },
                                    enabled = !revisando,
                                    modifier = Modifier.weight(1f)
                                ) { Text("Aprobar") }
                                Button(
                                    onClick = {
                                        revisando = true
                                        resultadoRevision = null
                                        viewModel.revisarDocumento(actual.id, pendiente?.id, ReglasRevision.RECHAZADO, observacionNueva) { error ->
                                            revisando = false
                                            resultadoRevision = error ?: if (pendiente == null) {
                                                "Documento rechazado."
                                            } else {
                                                "Corrección rechazada. Se conserva la versión vigente."
                                            }
                                            if (error == null) observacionNueva = ""
                                        }
                                    },
                                    enabled = !revisando,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.weight(1f)
                                ) { Text("Rechazar") }
                            }
                        }
                    }
                }
                if (puedeRevisar && pendiente == null && ReglasRevision.estadoOpuesto(actual.estado) != null) {
                    OutlinedButton(
                        onClick = { resultadoRevision = null; decisionParaRectificar = actual },
                        enabled = !revisando,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Rectificar decisión") }
                }
                resultadoRevision?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (cambios.isNotEmpty()) {
                    val resueltas = cambios.filter { it.estado != ReglasRevision.PENDIENTE }
                    OutlinedButton(onClick = { versionesExpandidas = !versionesExpandidas },
                        modifier = Modifier.fillMaxWidth()) {
                        Text(if (versionesExpandidas) "Ocultar versiones" else "Historial de versiones (${resueltas.size})")
                    }
                    if (versionesExpandidas) resueltas.forEach { cambio ->
                        TarjetaVersion(cambio, esPendiente = false, onAbrir = abrirAdjunto)
                    }
                }
                if (!actual.soloEstado) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Historial del documento", style = MaterialTheme.typography.titleMedium)
                        Text("Creación, ediciones, revisiones y otras acciones, con su autor y fecha.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (historial.isEmpty()) {
                            Text("No hay eventos registrados. Los documentos anteriores a la auditoría pueden no tener historial previo.",
                                style = MaterialTheme.typography.bodySmall)
                        } else {
                            val visibles = if (historialExpandido) historial else historial.take(3)
                            visibles.forEach { evento ->
                                Text("${evento.accion} · ${evento.actorNombre} · ${formatearFecha(evento.fecha)}",
                                    style = MaterialTheme.typography.bodyMedium)
                                Text(evento.descripcion, style = MaterialTheme.typography.bodySmall)
                            }
                            if (historial.size > 3) {
                                TextButton(onClick = { historialExpandido = !historialExpandido }) {
                                    Text(if (historialExpandido) "Mostrar menos" else "Mostrar historial completo (${historial.size})")
                                }
                            }
                        }
                    }
                }
                }
                if (viewModel.puedeSolicitar(actual) && pendiente == null) {
                    val rechazada = cambios.firstOrNull()?.takeIf {
                        it.solicitanteId == usuarioId && it.estado == ReglasRevision.RECHAZADO
                    }
                    Button(onClick = { onEditar(rechazada?.id) }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (rechazada != null) "Corregir y reenviar" else "Solicitar corrección")
                    }
                }
                errorAlAbrir?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                errorAlEliminar?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
                if (viewModel.puedeRetirar(actual)) {
                    OutlinedButton(
                        onClick = { motivoRetiro = ""; mostrarConfirmacion = true },
                        enabled = !eliminando && !revisando,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (eliminando) "Enviando a papelera…" else "Enviar a papelera",
                            color = MaterialTheme.colorScheme.error)
                    }
                    if (mostrarConfirmacion) {
                        val conPlazo = PapeleraRetencion.admiteBorradoDefinitivo(actual, cambios.isNotEmpty())
                        AlertDialog(
                            onDismissRequest = { mostrarConfirmacion = false },
                            title = { Text("¿Enviar a papelera?") },
                            text = {
                                Column(Modifier.verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(if (conPlazo) {
                                        "RR. HH. podrá restaurarlo durante 20 días. Luego se eliminará y se conservará su evento de auditoría."
                                    } else {
                                        "El documento saldrá del listado. RR. HH. podrá restaurarlo con su estado, adjuntos e historial."
                                    })
                                    OutlinedTextField(
                                        value = motivoRetiro,
                                        onValueChange = { motivoRetiro = it.take(500) },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text("Motivo del retiro") },
                                        minLines = 2,
                                        maxLines = 4
                                    )
                                }
                            },
                            confirmButton = {
                                TextButton(
                                    enabled = !eliminando && motivoRetiro.isNotBlank(),
                                    onClick = {
                                        mostrarConfirmacion = false
                                        eliminando = true
                                        errorAlEliminar = null
                                        viewModel.eliminarDocumento(actual, motivoRetiro) { eliminado ->
                                            if (eliminado) onVolver()
                                            else {
                                                eliminando = false
                                                errorAlEliminar = "No fue posible enviar el documento a papelera."
                                            }
                                        }
                                    }
                                ) { Text("Enviar", color = MaterialTheme.colorScheme.error) }
                            },
                            dismissButton = {
                                TextButton(onClick = { mostrarConfirmacion = false }) { Text("Cancelar") }
                            }
                        )
                    }
                }
            }
            OutlinedButton(onClick = onVolver, modifier = Modifier.fillMaxWidth()) {
                Text("Volver al listado")
            }
        }
    }

    decisionParaRectificar?.let { decision ->
        DialogoRectificacion(
            documento = decision,
            viewModel = viewModel,
            onCerrar = { decisionParaRectificar = null },
            onRectificada = {
                decisionParaRectificar = null
                resultadoRevision = "Decisión rectificada y registrada en el historial."
            }
        )
    }
}

@Composable
private fun DialogoRectificacion(
    documento: Documento, viewModel: DocumentoViewModel, onCerrar: () -> Unit, onRectificada: () -> Unit
) {
    val nuevoEstado = ReglasRevision.estadoOpuesto(documento.estado) ?: return
    var motivo by rememberSaveable(documento.id) { mutableStateOf("") }
    var guardando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!guardando) onCerrar() },
        title = { Text("Rectificar decisión") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("El estado del documento cambiará de ${documento.estado} a $nuevoEstado. Sus archivos y versiones seguirán disponibles.")
                OutlinedTextField(
                    value = motivo,
                    onValueChange = { motivo = it.take(500); error = null },
                    label = { Text("Motivo de la rectificación") },
                    enabled = !guardando,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 4
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !guardando && motivo.isNotBlank(),
                onClick = {
                    guardando = true
                    viewModel.rectificarDecision(documento, motivo) { resultado ->
                        guardando = false
                        if (resultado == null) onRectificada() else error = resultado
                    }
                }
            ) { Text("Confirmar rectificación") }
        },
        dismissButton = {
            TextButton(onClick = onCerrar, enabled = !guardando) { Text("Cancelar") }
        }
    )
}

@Composable
private fun TarjetaVersion(cambio: CambioDocumento, esPendiente: Boolean, onAbrir: (AdjuntoDocumento) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(if (esPendiente) "Corrección pendiente" else "Solicitud #${cambio.id} · ${cambio.estado}",
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(cambio.propuesta.nombre, style = MaterialTheme.typography.bodyLarge)
            if (cambio.propuesta.descripcion.isNotBlank()) Text(cambio.propuesta.descripcion)
            Text("Campos: ${cambio.campos}", style = MaterialTheme.typography.bodySmall)
            if (cambio.anterior.fechaLimite != cambio.propuesta.fechaLimite) {
                val fecha = cambio.propuesta.fechaLimite?.let(GestionDocumento::mostrarFecha) ?: "Sin fecha"
                Text("Fecha propuesta · $fecha", style = MaterialTheme.typography.bodySmall)
            }
            if (cambio.anterior.contratoId != cambio.propuesta.contratoId) {
                val vinculo = cambio.propuesta.contratoId?.let { "Contrato #$it" } ?: "Sin vínculo"
                Text("Vínculo propuesto · $vinculo", style = MaterialTheme.typography.bodySmall)
            }
            if (!esPendiente) Text("Versión anterior: ${cambio.anterior.nombre}", style = MaterialTheme.typography.bodySmall)
            Text("${cambio.solicitanteNombre} · ${formatearFecha(cambio.fechaSolicitud)}",
                style = MaterialTheme.typography.bodySmall)
            cambio.fechaRevision?.let { Text("Revisión de ${cambio.revisorNombre} · ${formatearFecha(it)}") }
            if (cambio.motivo.isNotBlank()) Text("Motivo: ${cambio.motivo}")
            val propuesta = cambio.propuesta.archivos()
            if (propuesta.isNotEmpty()) {
                Text("Adjuntos de la propuesta", style = MaterialTheme.typography.labelLarge)
                ListaAdjuntosDetalle(propuesta, onAbrir)
            }
            val anteriores = cambio.anterior.archivos()
            if (!esPendiente && anteriores.isNotEmpty()) {
                Text("Adjuntos de la versión anterior", style = MaterialTheme.typography.labelLarge)
                ListaAdjuntosDetalle(anteriores, onAbrir)
            }
        }
    }
}

@Composable
private fun ListaAdjuntosDetalle(
    archivos: List<AdjuntoDocumento>,
    onAbrir: (AdjuntoDocumento) -> Unit,
    onExportarPdf: ((AdjuntoDocumento) -> Unit)? = null
) {
    archivos.forEach { archivo ->
        key(archivo.uri) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MiniaturaAdjunto(archivo)
                Column(Modifier.weight(1f)) {
                    Text(archivo.nombre, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { onAbrir(archivo) }) { Text("Abrir adjunto") }
                    if (onExportarPdf != null && (archivo.nombre.endsWith(".pdf", true) ||
                            Uri.parse(archivo.uri).lastPathSegment?.endsWith(".pdf", true) == true)
                    ) TextButton(onClick = { onExportarPdf(archivo) }) { Text("Descargar copia PDF") }
                }
            }
        }
    }
}

private fun formatearFecha(timestamp: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))
