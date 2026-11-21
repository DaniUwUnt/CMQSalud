package cl.duoc.cmqsalud.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.duoc.cmqsalud.data.remote.GrupoEquipo
import cl.duoc.cmqsalud.model.MensajeEquipo
import cl.duoc.cmqsalud.model.MiembroEquipo
import cl.duoc.cmqsalud.ui.components.AppHeader
import cl.duoc.cmqsalud.ui.components.AvatarPerfil
import cl.duoc.cmqsalud.viewmodel.EquipoViewModel
import java.text.DateFormat
import java.util.Date

@Composable
fun EquipoScreen(viewModel: EquipoViewModel) {
    val local by viewModel.grupoLocal.collectAsStateWithLifecycle(GrupoEquipo(emptyList(), emptyList()))
    val remoto by viewModel.compartido.collectAsStateWithLifecycle()
    val accion by viewModel.accion.collectAsStateWithLifecycle()
    val miembroId = remoto.miembroId
    val compartido = miembroId != null
    val grupo = if (compartido) remoto.grupo else local
    val miId = miembroId ?: viewModel.usuarioId
    var directorio by rememberSaveable { mutableStateOf(false) }
    var invitar by remember { mutableStateOf(false) }
    var salir by remember { mutableStateOf(false) }
    var texto by remember(miId) { mutableStateOf("") }

    Scaffold(topBar = { AppHeader(titulo = "Equipo", subtitulo = "Funcionarios y conversación interna") }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(if (compartido) "Grupo compartido de prueba" else "Equipo en este dispositivo",
                        style = MaterialTheme.typography.titleMedium)
                    val estado = when {
                        !compartido -> "El chat y la presencia local se ven en esta instalación."
                        remoto.sinConexion -> "Sin conexión al grupo. Presencia sin confirmar."
                        grupo == null -> "Conectando al grupo…"
                        else -> {
                            val enLinea = grupo.miembros.count { it.enLinea }
                            val desconectados = grupo.miembros.size - enLinea
                            val estadoDesconexion = if (desconectados == 1) "desconectado" else "desconectados"
                            "$enLinea en línea · $desconectados $estadoDesconexion"
                        }
                    }
                    Text(estado, style = MaterialTheme.typography.bodySmall)
                    if (compartido) {
                        TextButton(onClick = { viewModel.limpiarError(); salir = true }) { Text("Salir del grupo compartido") }
                    } else if (viewModel.servicioConfigurado) {
                        TextButton(onClick = { viewModel.limpiarError(); invitar = true }) { Text("Unirse a grupo compartido") }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !directorio, onClick = { directorio = false }, label = { Text("Chat general") })
                FilterChip(selected = directorio, onClick = { directorio = true }, label = { Text("Funcionarios") })
            }
            if (!invitar && !salir) accion.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (grupo == null && !remoto.sinConexion) {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            }
            if (directorio) {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(grupo?.miembros.orEmpty(), key = { it.id }) { miembro ->
                        FilaFuncionario(miembro, miembro.id == miId, !compartido || !remoto.sinConexion)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            } else {
                val mensajes = grupo?.mensajes.orEmpty()
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true,
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
                    items(mensajes, key = { "${it.autorId}/${it.id}" }) { mensaje ->
                        BurbujaMensaje(mensaje, mensaje.autorId == miId)
                    }
                    if (grupo != null && mensajes.isEmpty()) item {
                        Text("Todavía no hay mensajes.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        texto, { texto = it.take(MensajeEquipo.MAX_TEXTO) },
                        modifier = Modifier.weight(1f),
                        enabled = !accion.ejecutando,
                        label = { Text("Mensaje al equipo") },
                        maxLines = 3
                    )
                    IconButton(
                        enabled = texto.isNotBlank() && !accion.ejecutando,
                        onClick = { viewModel.enviar(texto) { texto = "" } }
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Enviar mensaje")
                    }
                }
            }
        }
    }

    if (invitar) {
        var codigo by remember { mutableStateOf("") }
        var alias by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!accion.ejecutando) invitar = false },
            title = { Text("Unirse al grupo de prueba") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Pide una invitación individual a quien organiza la demostración y usa un alias ficticio.")
                    OutlinedTextField(alias, { alias = it.take(60) }, label = { Text("Alias de prueba") }, singleLine = true)
                    OutlinedTextField(codigo, { codigo = it.take(64) }, label = { Text("Código de invitación") }, singleLine = true)
                    accion.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !accion.ejecutando && codigo.isNotBlank() && alias.isNotBlank(),
                    onClick = { viewModel.unirse(codigo, alias) { invitar = false } }) { Text("Unirme") }
            },
            dismissButton = {
                TextButton(enabled = !accion.ejecutando, onClick = { invitar = false }) { Text("Cancelar") }
            }
        )
    }
    if (salir) {
        AlertDialog(
            onDismissRequest = { if (!accion.ejecutando) salir = false },
            title = { Text("¿Salir del grupo compartido?") },
            text = { Text(accion.error ?: "Necesitarás otra invitación para volver a este grupo.") },
            confirmButton = {
                TextButton(enabled = !accion.ejecutando, onClick = { viewModel.salir { salir = false } }) {
                    Text("Salir del grupo")
                }
            },
            dismissButton = {
                TextButton(enabled = !accion.ejecutando, onClick = { salir = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun FilaFuncionario(miembro: MiembroEquipo, soyYo: Boolean, actualizado: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        AvatarPerfil(miembro.nombre)
        Column(Modifier.weight(1f)) {
            Text(if (soyYo) "${miembro.nombre} (tú)" else miembro.nombre, style = MaterialTheme.typography.titleSmall)
            if (miembro.cargo.isNotBlank()) Text(miembro.cargo, style = MaterialTheme.typography.bodySmall)
        }
        Text(when {
            !actualizado -> "Sin confirmar"
            miembro.enLinea -> "En línea"
            else -> "Desconectado"
        }, style = MaterialTheme.typography.labelMedium, color = if (miembro.enLinea && actualizado) {
            MaterialTheme.colorScheme.primary
        } else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BurbujaMensaje(mensaje: MensajeEquipo, propio: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (propio) Arrangement.End else Arrangement.Start) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = if (propio) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(.84f)
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(if (propio) "Tú" else mensaje.autor, style = MaterialTheme.typography.labelLarge)
                Text(mensaje.texto, style = MaterialTheme.typography.bodyMedium)
                val hora = remember(mensaje.fecha) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(mensaje.fecha)) }
                Text(hora, Modifier.align(Alignment.End), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
