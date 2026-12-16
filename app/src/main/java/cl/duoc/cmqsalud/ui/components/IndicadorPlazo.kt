package cl.duoc.cmqsalud.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.GestionDocumento
import cl.duoc.cmqsalud.ui.theme.temaOscuro
import java.time.LocalDate
import kotlinx.coroutines.delay

@Composable
internal fun diaActual(): Long {
    val dia by produceState(LocalDate.now().toEpochDay()) {
        while (true) {
            delay(60_000L)
            value = LocalDate.now().toEpochDay()
        }
    }
    return dia
}

@Composable
internal fun IndicadorPlazo(doc: Documento, hoy: Long) {
    val fecha = doc.fechaLimite ?: return
    if (doc.soloEstado || doc.deletedAt != null) return
    val colores = MaterialTheme.colorScheme
    val (fondo, texto) = when {
        fecha <= hoy -> colores.errorContainer to colores.onErrorContainer
        fecha <= hoy + 7 -> if (temaOscuro()) Color(0xFF593D0D) to Color(0xFFFFE4A2)
            else Color(0xFFFFE9BA) to Color(0xFF694300)
        fecha <= hoy + GestionDocumento.DIAS_AVISO_PLAZO -> colores.primaryContainer to colores.onPrimaryContainer
        else -> colores.surface to colores.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(8.dp), color = fondo, contentColor = texto) {
        Text(GestionDocumento.estadoPlazo(fecha, hoy), modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium)
    }
}
