package cl.duoc.cmqsalud.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.GestionDocumento
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun documentosDelMes(documentos: List<Documento>, inicio: Long, fin: Long) =
    documentos.filter { !it.soloEstado && it.deletedAt == null && it.fechaLimite != null && it.fechaLimite in inicio until fin }
        .sortedBy { it.fechaLimite }

@Composable
internal fun CalendarioPlazos(
    inicio: Long, documentos: List<Documento>, seleccionado: Long?, hoy: Long,
    mover: (Long) -> Unit, elegir: (Long) -> Unit
) {
    val primero = LocalDate.ofEpochDay(inicio)
    val margen = primero.dayOfWeek.value - 1
    val conteo = documentos.groupingBy { it.fechaLimite }.eachCount()
    val titulo = primero.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale("es", "CL")))
    val paleta = MaterialTheme.colorScheme
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { mover(primero.minusMonths(1).toEpochDay()) }) {
                Icon(Icons.Outlined.ChevronLeft, "Mes anterior")
            }
            Text(titulo.replaceFirstChar { it.uppercase() }, Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { mover(primero.plusMonths(1).toEpochDay()) }) {
                Icon(Icons.Outlined.ChevronRight, "Mes siguiente")
            }
        }
        Row {
            for (letra in "LMXJVSD") Text(letra.toString(), Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium)
        }
        repeat((margen + primero.lengthOfMonth() + 6) / 7) { semana ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { indice ->
                    val numero = semana * 7 + indice - margen + 1
                    val dia = inicio + numero - 1
                    val cantidad = conteo[dia] ?: 0
                    if (numero !in 1..primero.lengthOfMonth()) Spacer(Modifier.weight(1f))
                    else Surface(onClick = { elegir(dia) }, selected = dia == seleccionado,
                        shape = MaterialTheme.shapes.small,
                        color = when {
                            dia == seleccionado -> paleta.primary
                            cantidad > 0 && dia <= hoy -> paleta.errorContainer
                            cantidad > 0 -> paleta.primaryContainer
                            else -> paleta.surface
                        },
                        modifier = Modifier.weight(1f).padding(1.dp).heightIn(min = 48.dp).semantics {
                            contentDescription = "${GestionDocumento.mostrarFecha(dia)}, $cantidad vencimientos"
                        }
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(numero.toString(), style = MaterialTheme.typography.bodyMedium)
                            if (cantidad > 0) Text("· $cantidad", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        TextButton(onClick = { mover(LocalDate.ofEpochDay(hoy).withDayOfMonth(1).toEpochDay()) }) {
            Text("Mes actual")
        }
        if (seleccionado != null) TextButton(onClick = { elegir(seleccionado) }) { Text("Ver todo el mes") }
        else Text("La cifra bajo cada día indica cuántos documentos vencen.", style = MaterialTheme.typography.bodySmall)
    }
}
