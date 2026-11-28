package cl.duoc.cmqsalud.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.duoc.cmqsalud.data.RolDemo
import cl.duoc.cmqsalud.data.SolicitudDatosPersonales
import cl.duoc.cmqsalud.data.UsuarioDemo
import cl.duoc.cmqsalud.model.ReglasRevision
import cl.duoc.cmqsalud.ui.components.AdminPanelHeader
import cl.duoc.cmqsalud.viewmodel.AuthViewModel
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModel
import java.text.DateFormat
import java.util.Date

@Composable
fun SeguimientoScreen(
    usuario: UsuarioDemo,
    authViewModel: AuthViewModel,
    documentos: DocumentoViewModel,
    onDocumento: (Int) -> Unit,
    onVolver: () -> Unit
) {
    val datos by authViewModel.solicitudesDatos.collectAsStateWithLifecycle(initialValue = emptyList())
    val seguimiento by documentos.seguimiento.collectAsStateWithLifecycle(initialValue = emptyList())
    val decisiones by documentos.decisionesDocumento.collectAsStateWithLifecycle(initialValue = emptyList())
    val pendientes by documentos.documentosPorRevisar.collectAsStateWithLifecycle(initialValue = emptyList())
    val movimientos by documentos.movimientos.collectAsStateWithLifecycle(initialValue = emptyList())
    val autenticacion by authViewModel.estado.collectAsStateWithLifecycle()
    var revisar by remember { mutableStateOf<SolicitudDatosPersonales?>(null) }
    val revisorDatos = usuario.rol == RolDemo.RECURSOS_HUMANOS && usuario.accesoSensible
    LaunchedEffect(usuario.id) { authViewModel.marcarAvisosVistos() }

    Scaffold(topBar = { AdminPanelHeader("Seguimiento y avisos", "Solicitudes y resultados", onVolver) }) { innerPadding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (pendientes.isNotEmpty()) item {
                Text("Documentos por revisar", style = MaterialTheme.typography.titleLarge)
            }
            items(pendientes, key = { "pendiente_${it.id}" }) { documento ->
                Card(onClick = { onDocumento(documento.id) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(documento.nombre, style = MaterialTheme.typography.titleMedium)
                        Text("${documento.tipo} · Pendiente de revisión", color = MaterialTheme.colorScheme.primary)
                        Text("Registrado el ${fecha(documento.fechaCarga)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (movimientos.isNotEmpty()) item {
                Text("Movimientos de documentos", style = MaterialTheme.typography.titleLarge)
            }
            items(movimientos, key = { "movimiento_${it.id}" }) { movimiento ->
                val contenido: @Composable () -> Unit = {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(movimiento.nombre, style = MaterialTheme.typography.titleMedium)
                        Text(movimiento.mensaje, color = MaterialTheme.colorScheme.primary)
                        Text(fecha(movimiento.fecha), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (movimiento.disponible) {
                    Card(onClick = { onDocumento(movimiento.documentoId) }, modifier = Modifier.fillMaxWidth(),
                        content = { contenido() })
                } else {
                    Card(Modifier.fillMaxWidth(), content = { contenido() })
                }
            }
            item { Text("Correcciones documentales", style = MaterialTheme.typography.titleLarge) }
            if (seguimiento.isEmpty()) item { Text("No hay correcciones documentales en tu bandeja.") }
            items(seguimiento, key = { "documento_${it.cambio.id}" }) { item ->
                val cambio = item.cambio
                Card(onClick = { onDocumento(item.documento.id) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(cambio.propuesta.nombre, style = MaterialTheme.typography.titleMedium)
                        Text(if (cambio.estado == ReglasRevision.PENDIENTE) "Pendiente de revisión" else "Resultado: ${cambio.estado}",
                            color = MaterialTheme.colorScheme.primary)
                        Text("Solicitó ${cambio.solicitanteNombre} · ${fecha(cambio.fechaSolicitud)}",
                            style = MaterialTheme.typography.bodySmall)
                        cambio.fechaRevision?.let { Text("Revisó ${cambio.revisorNombre} · ${fecha(it)}") }
                        if (cambio.motivo.isNotBlank()) Text("Motivo: ${cambio.motivo}")
                        Text("Ver documento y versiones", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            if (decisiones.isNotEmpty()) item {
                Text("Decisiones del documento", style = MaterialTheme.typography.titleLarge)
            }
            items(decisiones, key = { "decision_${it.id}" }) { documento ->
                Card(onClick = { onDocumento(documento.id) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(documento.nombre, style = MaterialTheme.typography.titleMedium)
                        Text("Resultado: ${documento.estado}", color = MaterialTheme.colorScheme.primary)
                        documento.fechaRevision?.let { Text("Revisó ${documento.revisadoPor} · ${fecha(it)}") }
                        if (documento.observacionRevision.isNotBlank()) Text(documento.observacionRevision)
                    }
                }
            }
            item { Text("Datos personales oficiales", style = MaterialTheme.typography.titleLarge) }
            if (datos.isEmpty()) item { Text("No hay solicitudes de cambio de datos oficiales.") }
            items(datos, key = { it.id }) { solicitud ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(solicitud.titular, style = MaterialTheme.typography.titleMedium)
                        Text(if (solicitud.estado == ReglasRevision.PENDIENTE) "Pendiente de revisión" else "Resultado: ${solicitud.estado}")
                        if (solicitud.nombreAnterior != solicitud.nombreSolicitado)
                            Text("Nombre: ${solicitud.nombreAnterior} → ${solicitud.nombreSolicitado}")
                        if (solicitud.rutAnterior != solicitud.rutSolicitado)
                            Text("RUT: ${solicitud.rutAnterior} → ${solicitud.rutSolicitado}")
                        Text("Solicitud del ${fecha(solicitud.fecha)}", style = MaterialTheme.typography.bodySmall)
                        if (solicitud.fechaRevision > 0L)
                            Text("Revisó ${solicitud.revisor} · ${fecha(solicitud.fechaRevision)}")
                        if (solicitud.motivo.isNotBlank()) Text("Motivo: ${solicitud.motivo}")
                        if (revisorDatos && solicitud.estado == ReglasRevision.PENDIENTE) {
                            OutlinedButton(onClick = { revisar = solicitud }) { Text("Resolver solicitud") }
                        }
                    }
                }
            }
        }
    }
    revisar?.let { solicitud ->
        var motivo by remember(solicitud.id) { mutableStateOf("") }
        var error by remember(solicitud.id) { mutableStateOf<String?>(null) }
        fun resolver(resultado: String) {
            authViewModel.revisarDatos(solicitud.id, resultado, motivo) {
                if (it == null) revisar = null else error = it
            }
        }
        AlertDialog(
            onDismissRequest = { if (!autenticacion.procesando) revisar = null },
            title = { Text("Revisar datos oficiales") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(motivo, { motivo = it.take(500); error = null },
                        label = { Text("Motivo del rechazo u observación") })
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    TextButton(enabled = !autenticacion.procesando, onClick = { resolver(ReglasRevision.RECHAZADO) }) {
                        Text("Rechazar")
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !autenticacion.procesando, onClick = { resolver(ReglasRevision.APROBADO) }) { Text("Aprobar") }
            },
            dismissButton = { TextButton(onClick = { revisar = null }) { Text("Cancelar") } }
        )
    }
}

private fun fecha(timestamp: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timestamp))
