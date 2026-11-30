package cl.duoc.cmqsalud.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import cl.duoc.cmqsalud.BuildConfig
import cl.duoc.cmqsalud.data.ConfiguracionServidor
import cl.duoc.cmqsalud.data.leerCodigoSala
import java.net.URI

@Composable
fun ConfigurarServidorDialog(configuracion: ConfiguracionServidor, cerrar: () -> Unit) {
    val seleccion = configuracion.seleccion.value
    var direccion by rememberSaveable { mutableStateOf(seleccion.url) }
    var codigoSala by remember { mutableStateOf("") }
    var soloCodigo by rememberSaveable { mutableStateOf(seleccion.requierePase || seleccion.url.isBlank()) }
    var invalida by rememberSaveable { mutableStateOf(false) }
    val mostrarCodigo = soloCodigo || configuracion.requierePase(direccion)
    val destino = remember(codigoSala) { leerCodigoSala(codigoSala)?.origen }
    fun guardar(valor: String, codigo: String = "") {
        if (configuracion.guardar(valor, codigo)) cerrar() else invalida = true
    }

    AlertDialog(
        onDismissRequest = cerrar,
        title = { Text("Servidor de prueba") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!soloCodigo) {
                    OutlinedTextField(
                        value = direccion,
                        onValueChange = { direccion = it; invalida = false },
                        label = { Text("URL base HTTPS") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        isError = invalida && !mostrarCodigo,
                        supportingText = if (invalida && !mostrarCodigo) {
                            { Text("Escribe una URL HTTPS válida o elige un modo de prueba.") }
                        } else null
                    )
                }
                if (mostrarCodigo) {
                    OutlinedTextField(
                        value = codigoSala,
                        onValueChange = { codigoSala = it; invalida = false },
                        label = { Text("Código de invitación") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                        isError = invalida,
                        supportingText = when {
                            invalida -> { { Text("Pega una invitación completa para esta sala.") } }
                            destino != null -> { { Text(URI(destino).host) } }
                            soloCodigo -> { { Text("El código incluye la dirección de la sala.") } }
                            else -> null
                        }
                    )
                }
                TextButton(onClick = {
                    soloCodigo = !soloCodigo
                    invalida = false
                }) { Text(if (soloCodigo) "Escribir URL" else "Usar una invitación") }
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
        confirmButton = {
            TextButton(
                onClick = { guardar(if (soloCodigo) "" else direccion, if (mostrarCodigo) codigoSala else "") },
                enabled = !soloCodigo || codigoSala.isNotBlank()
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = cerrar) { Text("Cancelar") } }
    )
}
