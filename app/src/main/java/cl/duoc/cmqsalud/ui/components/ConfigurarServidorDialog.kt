package cl.duoc.cmqsalud.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cl.duoc.cmqsalud.BuildConfig
import cl.duoc.cmqsalud.data.ConfiguracionServidor

@Composable
fun ConfigurarServidorDialog(configuracion: ConfiguracionServidor, cerrar: () -> Unit) {
    var direccion by rememberSaveable { mutableStateOf(configuracion.url.value) }
    var invalida by rememberSaveable { mutableStateOf(false) }
    fun guardar(valor: String) {
        if (configuracion.guardar(valor)) cerrar() else invalida = true
    }

    AlertDialog(
        onDismissRequest = cerrar,
        title = { Text("Servidor de prueba") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("El catálogo y el grupo compartido usan esta misma URL base. Puedes usar el catálogo local sin servidor.")
                OutlinedTextField(
                    value = direccion,
                    onValueChange = { direccion = it; invalida = false },
                    label = { Text("URL base HTTPS") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    isError = invalida,
                    supportingText = if (invalida) {
                        { Text("Escribe una URL HTTPS válida o elige un modo de prueba.") }
                    } else null
                )
                if (ConfiguracionServidor.salaPreparada.isNotBlank()) {
                    TextButton(onClick = { guardar(ConfiguracionServidor.salaPreparada) }) { Text("Usar sala de esta APK") }
                }
                if (BuildConfig.DEBUG) {
                    TextButton(onClick = { guardar(ConfiguracionServidor.USB) }) { Text("Teléfono por USB") }
                    TextButton(onClick = { guardar(ConfiguracionServidor.EMULADOR) }) { Text("Emulador Android") }
                    Text("El modo USB requiere el servidor de prueba y adb reverse.", style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { guardar("") }) { Text("Usar solo catálogo local") }
            }
        },
        confirmButton = { TextButton(onClick = { guardar(direccion) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = cerrar) { Text("Cancelar") } }
    )
}
