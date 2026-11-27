package cl.duoc.cmqsalud.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import cl.duoc.cmqsalud.data.AdjuntoUtils
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.viewmodel.EquipoViewModel
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

@Composable
internal fun DocumentosGrupoPanel(viewModel: EquipoViewModel, miembroId: String?, modifier: Modifier = Modifier) {
    val estado by viewModel.documentosGrupo.collectAsStateWithLifecycle()
    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    var seleccionado by remember(miembroId) { mutableStateOf<Pair<String, Int>?>(null) }
    var confirmarRetiro by remember(miembroId) { mutableStateOf(false) }
    var mensaje by remember(miembroId) { mutableStateOf<String?>(null) }
    LaunchedEffect(viewModel, miembroId, ciclo) {
        if (miembroId != null) ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.actualizarDocumentos()
                delay(5_000L)
            }
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Documentos compartidos", style = MaterialTheme.typography.titleMedium)
        when {
            miembroId == null -> Text("Únete a un grupo desde la flecha de Equipo para ver sus documentos.")
            !estado.consultado -> Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> {
                estado.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (estado.documentos.isEmpty() && estado.error == null) {
                    Text("Todavía no hay copias compartidas. Puedes publicar una desde el detalle de un documento.")
                }
                LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(estado.documentos, key = { "${it.autorId}/${it.id}" }) { doc ->
                        Card(onClick = {
                            seleccionado = doc.autorId to doc.id
                            mensaje = null
                        }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(doc.nombre, style = MaterialTheme.typography.titleSmall, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis)
                                Text("${doc.tipo} · ${doc.autor}", style = MaterialTheme.typography.bodyMedium)
                                Text("${doc.adjuntos.size} adjuntos · ${fechaCopia(doc.fecha)}",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }

    val documento = estado.documentos.firstOrNull { seleccionado == (it.autorId to it.id) }
    if (documento != null && confirmarRetiro) {
        AlertDialog(
            onDismissRequest = { if (!estado.operando) confirmarRetiro = false },
            title = { Text("¿Retirar la copia del grupo?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("El registro original seguirá disponible en el celular donde se creó.")
                    mensaje?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !estado.operando, onClick = {
                    viewModel.retirarDocumento(documento) {
                        if (it.isSuccess) {
                            confirmarRetiro = false
                            seleccionado = null
                        } else mensaje = it.exceptionOrNull()?.message
                    }
                }) { Text("Retirar copia") }
            },
            dismissButton = { TextButton(enabled = !estado.operando, onClick = { confirmarRetiro = false }) { Text("Cancelar") } }
        )
    } else if (documento != null) {
        AlertDialog(
            onDismissRequest = { if (!estado.operando) seleccionado = null },
            title = { Text(documento.nombre) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${documento.tipo} · Compartido por ${documento.autor}")
                    Text("Estado al compartir: ${documento.estado}", style = MaterialTheme.typography.bodySmall)
                    if (documento.descripcion.isNotBlank()) Text(documento.descripcion)
                    documento.adjuntos.forEach { adjunto ->
                        TextButton(enabled = !estado.operando, onClick = {
                            mensaje = null
                            viewModel.abrirAdjunto(documento, adjunto) { respuesta ->
                                mensaje = respuesta.fold(
                                    { AdjuntoUtils.abrir(contexto, it.toString(), adjunto.nombre) },
                                    { it.message }
                                )
                            }
                        }) { Text("Abrir ${adjunto.nombre}", maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                    if (estado.operando) CircularProgressIndicator()
                    mensaje?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(enabled = !estado.operando, onClick = { seleccionado = null }) { Text("Cerrar") } },
            dismissButton = if (documento.autorId == miembroId) ({
                TextButton(enabled = !estado.operando, onClick = {
                    mensaje = null
                    confirmarRetiro = true
                }) { Text("Retirar del grupo") }
            }) else null
        )
    }
}

@Composable
internal fun PublicarDocumentoGrupo(documento: Documento, viewModel: EquipoViewModel) {
    if (!viewModel.puedePublicar(documento)) return
    val remoto by viewModel.compartido.collectAsStateWithLifecycle()
    val estado by viewModel.documentosGrupo.collectAsStateWithLifecycle()
    val vinculo = remoto.miembroId ?: return
    var confirmar by remember(documento.id, vinculo) { mutableStateOf(false) }
    var mensaje by remember(documento.id, vinculo) { mutableStateOf<String?>(null) }
    var fallo by remember(documento.id, vinculo) { mutableStateOf(false) }
    OutlinedButton(enabled = !estado.operando, onClick = {
        mensaje = null
        confirmar = true
    }, modifier = Modifier.fillMaxWidth()) { Text("Compartir con el grupo") }
    mensaje?.let { Text(it, color = if (fallo) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
    if (confirmar) {
        AlertDialog(
            onDismissRequest = { if (!estado.operando) confirmar = false },
            title = { Text("Compartir copia de prueba") },
            text = {
                Text("Los integrantes invitados podrán abrir «${documento.nombre}» y sus adjuntos en Equipo → Compartidos. Usa archivos y datos ficticios.")
            },
            confirmButton = {
                TextButton(enabled = !estado.operando, onClick = {
                    viewModel.publicar(documento) {
                        confirmar = false
                        fallo = it.isFailure
                        mensaje = it.exceptionOrNull()?.message ?: "Copia disponible en Equipo → Compartidos."
                    }
                }) { Text(if (estado.operando) "Compartiendo…" else "Compartir copia") }
            },
            dismissButton = { TextButton(enabled = !estado.operando, onClick = { confirmar = false }) { Text("Cancelar") } }
        )
    }
}

private fun fechaCopia(fecha: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(fecha))
