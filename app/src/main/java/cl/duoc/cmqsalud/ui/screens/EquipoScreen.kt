package cl.duoc.cmqsalud.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.duoc.cmqsalud.data.remote.GrupoEquipo
import cl.duoc.cmqsalud.data.RolDemo
import cl.duoc.cmqsalud.model.MensajeEquipo
import cl.duoc.cmqsalud.model.MiembroEquipo
import cl.duoc.cmqsalud.notificaciones.claveChat
import cl.duoc.cmqsalud.ui.components.AppHeader
import cl.duoc.cmqsalud.ui.components.AvatarPerfil
import cl.duoc.cmqsalud.viewmodel.EquipoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.Base64

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EquipoScreen(viewModel: EquipoViewModel, onConfigurarServidor: () -> Unit) {
    val local by viewModel.grupoLocal.collectAsStateWithLifecycle(GrupoEquipo(emptyList(), emptyList()))
    val remoto by viewModel.compartido.collectAsStateWithLifecycle()
    val accion by viewModel.accion.collectAsStateWithLifecycle()
    val abrirChat by viewModel.abrirChatSolicitado.collectAsStateWithLifecycle()
    val miembroId = remoto.miembroId
    val compartido = miembroId != null
    val grupo = if (compartido) remoto.grupo else local
    val miId = miembroId ?: viewModel.usuarioId
    var directorio by rememberSaveable { mutableStateOf(false) }
    var invitar by remember { mutableStateOf(false) }
    var salir by remember { mutableStateOf(false) }
    var texto by rememberSaveable(miId, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    var mensajeEnviado by remember(miId) { mutableStateOf<String?>(null) }
    var grupoExpandido by rememberSaveable { mutableStateOf(false) }
    var abrirAlFinal by remember(miId) { mutableStateOf(false) }
    val tecladoVisible = WindowInsets.isImeVisible

    DisposableEffect(viewModel, directorio) {
        viewModel.mostrarChat(!directorio)
        onDispose { viewModel.mostrarChat(false) }
    }
    LaunchedEffect(abrirChat) {
        if (abrirChat) {
            directorio = false
            abrirAlFinal = true
            viewModel.consumirAperturaChat()
        }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            AppHeader(titulo = "Equipo", subtitulo = "Funcionarios y conversación interna") {
                if (!tecladoVisible) {
                    IconButton(onClick = { grupoExpandido = !grupoExpandido }) {
                        Icon(
                            if (grupoExpandido) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (grupoExpandido) "Ocultar opciones del grupo" else "Mostrar opciones del grupo"
                        )
                    }
                }
            }
        },
        bottomBar = {
            if (!directorio) {
                Row(
                    Modifier.fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = texto,
                        onValueChange = {
                            texto = it.copy(text = it.text.take(MensajeEquipo.MAX_TEXTO))
                        },
                        modifier = Modifier.weight(1f),
                        label = { Text("Mensaje al equipo") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        maxLines = 3
                    )
                    IconButton(
                        enabled = texto.text.isNotBlank() && !accion.ejecutando,
                        onClick = {
                            val enviado = texto.text
                            viewModel.enviar(enviado) { id ->
                                mensajeEnviado = id
                                if (texto.text == enviado) texto = TextFieldValue()
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Enviar mensaje")
                    }
                }
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (grupoExpandido && !tecladoVisible) {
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
                        TextButton(onClick = onConfigurarServidor) { Text("Configurar servidor") }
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
                val integrantes = remember(grupo) { grupo?.miembros.orEmpty().associateBy { it.id } }
                val historial = rememberLazyListState()
                val alFinal by remember(historial) {
                    derivedStateOf { historial.firstVisibleItemIndex == 0 && historial.firstVisibleItemScrollOffset == 0 }
                }
                val reciente = mensajes.firstOrNull()?.claveChat()
                var anterior by remember(miId) { mutableStateOf(reciente) }
                var nuevosMensajes by remember(miId) { mutableStateOf(false) }
                val indiceEnviado = mensajeEnviado?.let { id ->
                    mensajes.indexOfFirst { it.id == id && it.autorId == miId }
                } ?: -1
                // Solicita la posición antes de que la lista conserve la fila que estaba visible.
                SideEffect {
                    when {
                        indiceEnviado >= 0 -> {
                            historial.requestScrollToItem(indiceEnviado)
                            mensajeEnviado = null
                            nuevosMensajes = false
                        }
                        abrirAlFinal && reciente != null -> {
                            historial.requestScrollToItem(0)
                            abrirAlFinal = false
                            nuevosMensajes = false
                        }
                        reciente != null && (reciente != anterior || nuevosMensajes) && (tecladoVisible || alFinal) -> {
                            historial.requestScrollToItem(0)
                            nuevosMensajes = false
                        }
                        reciente != anterior -> nuevosMensajes = reciente != null
                    }
                    anterior = reciente
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true,
                    state = historial,
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
                    items(mensajes, key = MensajeEquipo::claveChat) { mensaje ->
                        BurbujaMensaje(mensaje, mensaje.autorId == miId, integrantes[mensaje.autorId])
                    }
                    if (grupo != null && mensajes.isEmpty()) item {
                        Text("Todavía no hay mensajes.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (nuevosMensajes && !alFinal && !tecladoVisible) {
                    TextButton(
                        onClick = {
                            historial.requestScrollToItem(0)
                            nuevosMensajes = false
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) { Text("Ver mensajes nuevos") }
                }
            }
        }
    }

    if (invitar) {
        var codigo by remember { mutableStateOf("") }
        var alias by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!accion.ejecutando) { invitar = false; viewModel.limpiarError() } },
            title = { Text("Unirse al grupo de prueba") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Pide una invitación individual a quien organiza la demostración y usa un alias ficticio.")
                    Text("Tu rol, tu cargo y tu foto de perfil serán visibles para el grupo.", style = MaterialTheme.typography.bodySmall)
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
                TextButton(enabled = !accion.ejecutando, onClick = { invitar = false; viewModel.limpiarError() }) { Text("Cancelar") }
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
        AvatarEquipo(miembro.nombre, miembro.foto)
        Column(Modifier.weight(1f)) {
            Text(if (soyYo) "${miembro.nombre} (tú)" else miembro.nombre, style = MaterialTheme.typography.titleSmall)
            val rol = etiquetaRol(miembro.rol)
            rol?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (miembro.cargo.isNotBlank() && miembro.cargo != rol) {
                Text(miembro.cargo, style = MaterialTheme.typography.bodySmall)
            }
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
private fun BurbujaMensaje(mensaje: MensajeEquipo, propio: Boolean, miembro: MiembroEquipo?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (propio) Arrangement.End else Arrangement.Start) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = if (propio) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(.84f)
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AvatarEquipo(mensaje.autor, miembro?.foto, tamano = 32.dp)
                    Column(Modifier.weight(1f)) {
                        Text(if (propio) "${mensaje.autor} (tú)" else mensaje.autor,
                            style = MaterialTheme.typography.labelLarge)
                        etiquetaRol(miembro?.rol ?: mensaje.rolAutor)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text(mensaje.texto, style = MaterialTheme.typography.bodyMedium)
                val hora = remember(mensaje.fecha) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(mensaje.fecha)) }
                Text(hora, Modifier.align(Alignment.End), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private fun etiquetaRol(codigo: String?) = RolDemo.entries.firstOrNull { it.name == codigo }?.etiqueta

@Composable
private fun AvatarEquipo(nombre: String, codigo: String?, tamano: androidx.compose.ui.unit.Dp = 44.dp) {
    val foto by produceState<Bitmap?>(null, codigo) {
        value = if (codigo == null || codigo.length > 16_384) null else withContext(Dispatchers.IO) {
            runCatching {
                val datos = Base64.getDecoder().decode(codigo)
                val dimensiones = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(datos, 0, datos.size, dimensiones)
                if (dimensiones.outWidth in 1..256 && dimensiones.outHeight in 1..256) {
                    BitmapFactory.decodeByteArray(datos, 0, datos.size)
                } else null
            }.getOrNull()
        }
    }
    AvatarPerfil(nombre, foto, tamano)
}
