package cl.duoc.cmqsalud.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.duoc.cmqsalud.data.remote.GrupoEquipo
import cl.duoc.cmqsalud.data.RolDemo
import cl.duoc.cmqsalud.model.MensajeEquipo
import cl.duoc.cmqsalud.model.MiembroEquipo
import cl.duoc.cmqsalud.model.RespuestaEquipo
import cl.duoc.cmqsalud.notificaciones.claveChat
import cl.duoc.cmqsalud.ui.components.AppHeader
import cl.duoc.cmqsalud.ui.components.AvatarPerfil
import cl.duoc.cmqsalud.viewmodel.EquipoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Base64
import java.util.Locale

private enum class PestanaEquipo(val etiqueta: String) {
    CHAT("Chat general"), FUNCIONARIOS("Funcionarios")
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun EquipoScreen(viewModel: EquipoViewModel, onConfigurarServidor: () -> Unit) {
    val local by viewModel.grupoLocal.collectAsStateWithLifecycle(GrupoEquipo(emptyList(), emptyList()))
    val remoto by viewModel.compartido.collectAsStateWithLifecycle()
    val accion by viewModel.accion.collectAsStateWithLifecycle()
    val enviosFallidos by viewModel.enviosFallidos.collectAsStateWithLifecycle()
    val abrirChat by viewModel.abrirChatSolicitado.collectAsStateWithLifecycle()
    val miembroId = remoto.miembroId
    val compartido = miembroId != null
    val grupo = if (compartido) remoto.grupo else local
    val miId = miembroId ?: viewModel.usuarioId
    var pestana by rememberSaveable { mutableStateOf(PestanaEquipo.CHAT) }
    val enChat = pestana == PestanaEquipo.CHAT
    var mostrarIngreso by remember { mutableStateOf(false) }
    var salir by remember { mutableStateOf(false) }
    val texto = key(miId) { rememberTextFieldState() }
    var respuesta by remember(miId) { mutableStateOf<RespuestaEquipo?>(null) }
    val focoTexto = remember { FocusRequester() }
    val teclado = LocalSoftwareKeyboardController.current
    var mensajeEnviado by remember(miId) { mutableStateOf<String?>(null) }
    var grupoExpandido by rememberSaveable { mutableStateOf(false) }
    var abrirAlFinal by remember(miId) { mutableStateOf(false) }
    val tecladoVisible = WindowInsets.isImeVisible

    val soportaRespuestas = !compartido || (grupo?.versionGrupo ?: 0) >= 2
    val escriben = if (compartido && !remoto.sinConexion) {
        grupo?.miembros.orEmpty().filter { it.id != miId && it.enLinea && it.escribiendo }.map { it.nombre }
    } else emptyList()

    DisposableEffect(viewModel, enChat) {
        viewModel.mostrarChat(enChat)
        onDispose { viewModel.mostrarChat(false) }
    }
    LaunchedEffect(viewModel, texto, enChat, compartido) {
        if (enChat && compartido) {
            snapshotFlow { texto.text.toString() }.collect { viewModel.editarMensaje(it.isNotBlank()) }
        }
    }
    LaunchedEffect(abrirChat) {
        if (abrirChat) {
            pestana = PestanaEquipo.CHAT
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
            if (enChat) {
                Column(
                    Modifier.fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AnimatedVisibility(escriben.isNotEmpty()) {
                        IndicadorEscritura(escriben)
                    }
                    enviosFallidos.firstOrNull()?.let { fallido ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Sin enviar · ${fallido.texto}", Modifier.weight(1f), maxLines = 1,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            TextButton(enabled = !accion.ejecutando, onClick = {
                                viewModel.reintentar(fallido.id) { mensajeEnviado = it }
                            }) { Text("Reintentar") }
                            IconButton(enabled = !accion.ejecutando, onClick = { viewModel.descartarEnvio(fallido.id) }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Descartar envío pendiente")
                            }
                        }
                    }
                    respuesta?.let { cita ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CitaMensaje(cita, Modifier.weight(1f))
                            IconButton(onClick = { respuesta = null }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Quitar respuesta")
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        BasicTextField(
                            state = texto,
                            modifier = Modifier.weight(1f).focusRequester(focoTexto)
                                .semantics { contentDescription = "Mensaje al equipo" },
                            inputTransformation = InputTransformation.maxLength(MensajeEquipo.MAX_TEXTO),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
                            decorator = { contenido ->
                                Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                                        if (texto.text.isEmpty()) Text("Mensaje al equipo",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        contenido()
                                    }
                                }
                            }
                        )
                        IconButton(enabled = texto.text.isNotBlank() && !accion.ejecutando, onClick = {
                            if (viewModel.enviar(texto.text.toString(), respuesta?.referencia()) { mensajeEnviado = it }) {
                                texto.clearText()
                                respuesta = null
                                viewModel.editarMensaje(false)
                            }
                        }) { Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Enviar mensaje") }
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
                        }
                        TextButton(onClick = onConfigurarServidor) { Text("Configurar servidor") }
                    }
                }
            }
            if (!compartido && viewModel.servicioConfigurado && !tecladoVisible) {
                OutlinedButton(
                    onClick = { viewModel.limpiarError(); mostrarIngreso = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Conectar mi cuenta") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PestanaEquipo.entries.forEach { opcion ->
                    FilterChip(selected = pestana == opcion, onClick = { pestana = opcion }, label = { Text(opcion.etiqueta) })
                }
            }
            if (!mostrarIngreso && !salir) accion.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (grupo == null && !remoto.sinConexion) {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            }
            if (pestana == PestanaEquipo.FUNCIONARIOS) {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(grupo?.miembros.orEmpty(), key = { it.id }) { miembro ->
                        FilaFuncionario(miembro, miembro.id == miId, !compartido || !remoto.sinConexion)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            } else {
                val mensajes = grupo?.mensajes.orEmpty()
                val integrantes = remember(grupo) { grupo?.miembros.orEmpty().associateBy { it.id } }
                val zona = ZoneId.systemDefault()
                val fechas = remember(mensajes, zona) { mensajes.map { Instant.ofEpochMilli(it.fecha).atZone(zona).toLocalDate() } }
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
                    verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.Bottom)) {
                    itemsIndexed(mensajes, key = { _, mensaje -> mensaje.claveChat() }) { indice, mensaje ->
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (fechas.getOrNull(indice + 1) != fechas[indice]) SeparadorDia(fechas[indice])
                            BurbujaMensaje(mensaje, mensaje.autorId == miId, integrantes[mensaje.autorId],
                                onResponder = if (soportaRespuestas) ({
                                    respuesta = mensaje.citar()
                                    focoTexto.requestFocus()
                                    teclado?.show()
                                }) else null)
                        }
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

    if (mostrarIngreso) {
        var codigo by remember { mutableStateOf("") }
        var clave by remember { mutableStateOf("") }
        var porInvitacion by remember { mutableStateOf(false) }
        val confirmarCuenta = !porInvitacion || viewModel.requiereConfirmacionInvitacion()
        AlertDialog(
            onDismissRequest = { if (!accion.ejecutando) { mostrarIngreso = false; viewModel.limpiarError() } },
            title = { Text(if (porInvitacion) "Unirse con invitación" else "Conectar con Equipo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Entrarás con la cuenta de ${viewModel.nombreDeCuenta}.")
                    if (porInvitacion) {
                        OutlinedTextField(codigo, { codigo = it.take(64) },
                            enabled = !accion.ejecutando,
                            label = { Text("Código de invitación") }, singleLine = true)
                    }
                    if (confirmarCuenta) {
                        OutlinedTextField(clave, { clave = it },
                            enabled = !accion.ejecutando,
                            label = { Text("Contraseña de tu cuenta") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            visualTransformation = PasswordVisualTransformation())
                    }
                    accion.error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error)
                        if (viewModel.accesoDirecto && it.contains("invitación", ignoreCase = true)) {
                            TextButton(onClick = {
                                mostrarIngreso = false
                                viewModel.limpiarError()
                                onConfigurarServidor()
                            }) { Text("Cambiar invitación") }
                        }
                    }
                    if (!viewModel.accesoDirecto) {
                        TextButton(enabled = !accion.ejecutando, onClick = {
                            porInvitacion = !porInvitacion
                            viewModel.limpiarError()
                        }) { Text(if (porInvitacion) "Entrar con mi contraseña" else "Tengo una invitación") }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !accion.ejecutando && (!porInvitacion || codigo.isNotBlank()) &&
                        (!confirmarCuenta || clave.isNotBlank()),
                    onClick = { viewModel.conectar(clave, codigo.takeIf { porInvitacion }) { mostrarIngreso = false } }
                ) { Text(if (porInvitacion) "Unirme" else "Conectar") }
            },
            dismissButton = {
                TextButton(enabled = !accion.ejecutando, onClick = { mostrarIngreso = false; viewModel.limpiarError() }) { Text("Cancelar") }
            }
        )
    }
    if (salir) {
        AlertDialog(
            onDismissRequest = { if (!accion.ejecutando) salir = false },
            title = { Text("¿Salir del grupo compartido?") },
            text = {
                Text(accion.error ?: "Puedes volver a conectarte desde Equipo.")
            },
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
        AvatarEquipo(miembro.nombre, miembro.foto, enLinea = actualizado && miembro.enLinea)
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
private fun BurbujaMensaje(mensaje: MensajeEquipo, propio: Boolean, miembro: MiembroEquipo?, onResponder: (() -> Unit)?) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = if (propio) Alignment.CenterEnd else Alignment.CenterStart) {
        val ancho = maxWidth * .86f
        Surface(
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp,
                bottomStart = if (propio) 16.dp else 4.dp, bottomEnd = if (propio) 4.dp else 16.dp),
            color = if (propio) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(max = ancho)
        ) {
            Column(Modifier.padding(start = 11.dp, end = 8.dp, top = 5.dp, bottom = 7.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!propio) AvatarEquipo(mensaje.autor, miembro?.foto, tamano = 25.dp)
                    Column(Modifier.weight(1f, fill = false)) {
                        Text(if (propio) "${mensaje.autor} (tú)" else mensaje.autor,
                            style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        etiquetaRol(miembro?.rol ?: mensaje.rolAutor)?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (onResponder != null) IconButton(onClick = onResponder, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.Reply, contentDescription = "Responder a ${mensaje.autor}",
                            modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                mensaje.respuesta?.let { CitaMensaje(it) }
                Text(mensaje.texto, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodyMedium)
                val hora = remember(mensaje.fecha) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(mensaje.fecha)) }
                Text(hora, Modifier.align(Alignment.End), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CitaMensaje(cita: RespuestaEquipo, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = .74f)) {
        Column(Modifier.padding(horizontal = 9.dp, vertical = 5.dp)) {
            Text(cita.autor, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(cita.texto, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SeparadorDia(fecha: LocalDate) {
    val etiqueta = remember(fecha) {
        val formato = if (fecha.year == LocalDate.now().year) "d 'de' MMMM" else "d 'de' MMMM 'de' yyyy"
        fecha.format(DateTimeFormatter.ofPattern(formato, Locale.forLanguageTag("es-CL")))
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
            Text(etiqueta, Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun IndicadorEscritura(nombres: List<String>) {
    if (nombres.isEmpty()) return
    val transicion = rememberInfiniteTransition(label = "escritura")
    Row(Modifier.padding(horizontal = 5.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { indice ->
            val opacidad by transicion.animateFloat(
                initialValue = .3f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(360, delayMillis = indice * 110), RepeatMode.Reverse),
                label = "punto $indice"
            )
            Box(Modifier.size(5.dp).alpha(opacidad).background(MaterialTheme.colorScheme.primary, CircleShape))
        }
        val quienes = if (nombres.size > 2) "${nombres.first()} y ${nombres.size - 1} más" else nombres.joinToString(" y ")
        Text(if (nombres.size == 1) "$quienes está escribiendo" else "$quienes están escribiendo",
            Modifier.padding(start = 3.dp), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun etiquetaRol(codigo: String?) = RolDemo.entries.firstOrNull { it.name == codigo }?.etiqueta

@Composable
private fun AvatarEquipo(
    nombre: String, codigo: String?, tamano: androidx.compose.ui.unit.Dp = 44.dp, enLinea: Boolean? = null
) {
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
    Box {
        AvatarPerfil(nombre, foto, tamano)
        enLinea?.let { conectado ->
            Box(Modifier.align(Alignment.BottomEnd).size(13.dp)
                .background(if (conectado) Color(0xFF27A75E) else MaterialTheme.colorScheme.outline, CircleShape)
                .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape))
        }
    }
}
