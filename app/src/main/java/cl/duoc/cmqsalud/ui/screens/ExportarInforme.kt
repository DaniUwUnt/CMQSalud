package cl.duoc.cmqsalud.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import cl.duoc.cmqsalud.data.escribirInforme
import cl.duoc.cmqsalud.data.registrosInforme
import cl.duoc.cmqsalud.model.Documento
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
internal fun ExportarInforme(visibles: List<Documento>, enLinea: Boolean, error: String?) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    var aviso by remember { mutableStateOf<String?>(null) }
    var confirmar by remember { mutableStateOf(false) }
    var ocupado by remember { mutableStateOf(false) }
    val registros = registrosInforme(visibles)
    val exportar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) alcance.launch {
            ocupado = true
            try {
                check(error == null && registros.isNotEmpty())
                withContext(Dispatchers.IO) {
                    requireNotNull(contexto.contentResolver.openOutputStream(uri, "wt")).use {
                        escribirInforme(registros, it, enLinea)
                    }
                }
                aviso = "Informe guardado."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { aviso = "No se pudo guardar el informe. Revisa el destino y la conexión." }
            finally { ocupado = false }
        }
    }
    TextButton(enabled = !ocupado && visibles.isNotEmpty() && error == null, onClick = { confirmar = true }) {
        Text(if (ocupado) "Generando…" else "Informe PDF")
    }
    if (confirmar) AlertDialog(onDismissRequest = { confirmar = false }, title = { Text("Exportar informe") },
        text = { Text("Se incluirán ${registros.size} registros de la lista filtrada con sus titulares, tipos, estados y plazos. Se omiten datos restringidos y adjuntos. Elige un destino privado.") },
        confirmButton = {
            TextButton(enabled = registros.isNotEmpty() && error == null, onClick = {
                confirmar = false
                exportar.launch("CMQ-Informe-${LocalDate.now()}.pdf")
            }) { Text("Guardar PDF") }
        }, dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Cancelar") } })
    aviso?.let { AlertDialog(onDismissRequest = { aviso = null }, text = { Text(it) },
        confirmButton = { TextButton(onClick = { aviso = null }) { Text("Aceptar") } }) }
}
