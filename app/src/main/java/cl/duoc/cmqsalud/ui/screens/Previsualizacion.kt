package cl.duoc.cmqsalud.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cl.duoc.cmqsalud.data.AdjuntoUtils
import cl.duoc.cmqsalud.data.ArchivosEnLinea
import cl.duoc.cmqsalud.model.*
import cl.duoc.cmqsalud.ui.components.MiniaturaAdjunto
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

internal data class ConsumoAdjuntos(val cantidad: Int, val bytes: Long, val incompleto: Boolean) {
    val excedido get() = cantidad > ArchivosEnLinea.MAX_ADJUNTOS || bytes > ArchivosEnLinea.MAX_BYTES
}

@Composable
internal fun recordarConsumo(archivos: List<AdjuntoDocumento>, enLinea: Boolean): State<ConsumoAdjuntos?> =
    key(archivos, enLinea) {
        produceState<ConsumoAdjuntos?>(null) {
            if (enLinea) value = withContext(Dispatchers.IO) {
                val medidas = archivos.map { adjunto ->
                    val uri = Uri.parse(adjunto.uri)
                    if (uri.scheme == "file") uri.path?.let { File(it).length() } else adjunto.bytes
                }
                ConsumoAdjuntos(archivos.size, medidas.filterNotNull().sum(), null in medidas)
            }
        }
    }

@Composable
internal fun MedidorAdjuntos(consumo: ConsumoAdjuntos?) {
    if (consumo == null) {
        Text("Calculando tamaño…")
        return
    }
    val limite = ArchivosEnLinea.MAX_BYTES.toLong()
    val color = if (consumo.excedido) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    LinearProgressIndicator(progress = { (consumo.bytes.toFloat() / limite).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth(), color = color)
    val ayuda = when {
        consumo.excedido -> "Quita archivos para continuar. Máximo 8 adjuntos y 8 MB en total."
        consumo.incompleto -> "El servidor verificará el tamaño de los adjuntos anteriores al guardar."
        else -> String.format(Locale("es", "CL"), "%.2f MB libres de 8 MB · %d/8 archivos",
            (limite - consumo.bytes) / 1048576.0, consumo.cantidad)
    }
    Text(ayuda, color = color, style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun VistaPreviaDocumento(estado: DocumentoFormUiState, modelo: DocumentoViewModel, cerrar: () -> Unit) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var abriendo by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = cerrar, title = { Text("Vista previa") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(estado.nombre.ifBlank { "Sin título" }, style = MaterialTheme.typography.titleMedium)
            Text(estado.tipo.ifBlank { "Elige un tipo" } + " · " + estado.funcionario.ifBlank { "Elige un funcionario" })
            if (estado.descripcion.isNotBlank()) Text(estado.descripcion)
            estado.fechaLimite?.let { Text("${GestionDocumento.tituloPlazo(estado.tipo)} · ${GestionDocumento.mostrarFecha(it)}") }
            estado.contratoId?.let { Text("Contrato vinculado #$it") }
            if (TipoDocumental.esSensible(estado.tipo, estado.antecedenteSensible))
                Text("Acceso restringido", color = MaterialTheme.colorScheme.primary)
            Text("Adjuntos (${estado.adjuntos.size})", style = MaterialTheme.typography.labelLarge)
            estado.adjuntos.forEach { archivo ->
                TextButton(enabled = !abriendo, onClick = {
                    alcance.launch {
                        abriendo = true
                        try {
                            val uri = if (archivo.uri.startsWith("cmq-doc://")) modelo.abrirAdjunto(archivo)
                                else Uri.parse(archivo.uri)
                            error = AdjuntoUtils.abrir(contexto, uri.toString(), archivo.nombre)
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { error = "No se pudo abrir este adjunto." }
                        finally { abriendo = false }
                    }
                }, modifier = Modifier.fillMaxWidth()) {
                    MiniaturaAdjunto(archivo)
                    Text(archivo.nombre, Modifier.padding(start = 8.dp).weight(1f))
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton(onClick = cerrar) { Text("Volver al formulario") } })
}
