package cl.duoc.cmqsalud.ui.components

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.DocumentoFormUiState
import cl.duoc.cmqsalud.model.GestionDocumento
import java.time.LocalDate

@Composable
internal fun CamposGestionDocumento(
    estado: DocumentoFormUiState,
    contratos: List<Documento>,
    onFechaLimite: (Long?) -> Unit,
    onContrato: (Int?) -> Unit
) {
    val contexto = LocalContext.current
    GestionDocumento.tituloPlazo(estado.tipo)?.let { titulo ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val dia = estado.fechaLimite
            OutlinedButton(modifier = Modifier.weight(1f), enabled = !estado.guardando, onClick = {
                val inicial = dia?.let(LocalDate::ofEpochDay) ?: LocalDate.now()
                DatePickerDialog(contexto, { _, anio, mes, fecha ->
                    onFechaLimite(LocalDate.of(anio, mes + 1, fecha).toEpochDay())
                }, inicial.year, inicial.monthValue - 1, inicial.dayOfMonth).apply {
                    setTitle(titulo)
                }.show()
            }) {
                Text(dia?.let { "$titulo · ${GestionDocumento.mostrarFecha(it)}" } ?: "$titulo (opcional)")
            }
            if (dia != null) TextButton(enabled = !estado.guardando, onClick = { onFechaLimite(null) }) {
                Text("Quitar fecha")
            }
        }
    }
    if (estado.tipo != GestionDocumento.ANEXO) return
    var seleccionar by rememberSaveable { mutableStateOf(false) }
    val asociado = contratos.firstOrNull { it.id == estado.contratoId }
    OutlinedButton(
        onClick = { seleccionar = true },
        enabled = estado.titularId != null && !estado.guardando,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(asociado?.let { "Contrato vinculado · ${it.nombre}" }
            ?: if (estado.contratoId != null) "Contrato vinculado · No disponible" else "Vincular contrato (opcional)")
    }
    if (seleccionar) {
        AlertDialog(
            onDismissRequest = { seleccionar = false },
            title = { Text("Contrato del funcionario") },
            text = {
                if (contratos.isEmpty()) {
                    Text("Este funcionario no tiene contratos disponibles.")
                } else {
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(contratos, key = { it.id }) { contrato ->
                            TextButton(modifier = Modifier.fillMaxWidth(), onClick = {
                                onContrato(contrato.id)
                                seleccionar = false
                            }) {
                                Text("${contrato.nombre} · #${contrato.id} · ${contrato.estado}")
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { seleccionar = false }) { Text("Cerrar") } },
            dismissButton = {
                if (estado.contratoId != null) TextButton(onClick = {
                    onContrato(null)
                    seleccionar = false
                }) { Text("Quitar vínculo") }
            }
        )
    }
}

@Composable
internal fun ListaComprobacionDocumento(estado: DocumentoFormUiState) {
    val errores = estado.erroresRegistro()
    val requisitos = listOf(
        "Nombre del documento" to (errores.nombre == null),
        "Funcionario asociado" to (errores.funcionario == null),
        "Tipo documental" to (errores.tipo == null)
    )
    val respaldo = when (estado.tipo) {
        GestionDocumento.PERMISO -> "Solicitud o respaldo del permiso"
        GestionDocumento.CONTRATO -> "Copia del contrato"
        GestionDocumento.ANEXO -> "Copia del anexo"
        "Certificado" -> "Copia del certificado"
        else -> "Respaldo del documento"
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Antes de enviar", style = MaterialTheme.typography.titleMedium)
            requisitos.forEach { (nombre, completo) ->
                ComprobacionDocumento(nombre, if (completo) "Completo" else "Requerido")
            }
            if (estado.tipo.isNotBlank()) {
                ComprobacionDocumento(respaldo, if (estado.adjuntos.isNotEmpty()) "Adjunto" else "Sugerido")
            }
        }
    }
}

@Composable
private fun ComprobacionDocumento(nombre: String, estado: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(nombre, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(estado, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
