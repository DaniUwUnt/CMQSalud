package cl.duoc.cmqsalud.ui.screens

import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.foundation.clickable
import cl.duoc.cmqsalud.data.remote.AccesoEquipo
import cl.duoc.cmqsalud.ui.components.FechaCmq
import cl.duoc.cmqsalud.ui.theme.PreferenciasVisuales
import cl.duoc.cmqsalud.ui.theme.Tema
import cl.duoc.cmqsalud.ui.theme.Tamano
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import cl.duoc.cmqsalud.data.PerfilUsuarioDemo
import cl.duoc.cmqsalud.data.RolDemo
import cl.duoc.cmqsalud.ui.components.AppHeader
import cl.duoc.cmqsalud.ui.components.AvatarPerfil
import cl.duoc.cmqsalud.ui.components.CampoContrasena
import cl.duoc.cmqsalud.viewmodel.AuthViewModel

@Composable
fun PerfilScreen(
    viewModel: AuthViewModel,
    onCerrarSesion: () -> Unit,
    onActivarBiometria: (String) -> Unit,
    notificacionesActivas: Boolean,
    onConfigurarAvisos: (Boolean) -> Unit,
    rolEquipo: RolDemo? = null
) {
    val autenticacion by viewModel.estado.collectAsStateWithLifecycle()
    val usuario = autenticacion.usuario
    var perfil by remember(usuario?.id) { mutableStateOf(viewModel.perfilActual()) }
    var editarContacto by rememberSaveable { mutableStateOf(false) }
    var consentimiento by rememberSaveable { mutableStateOf(false) }
    var confirmarQuitarFoto by rememberSaveable { mutableStateOf(false) }
    var mensajeContacto by remember { mutableStateOf<String?>(null) }
    var mensajeFoto by remember { mutableStateOf<String?>(null) }
    val accesoActivado = usuario != null && autenticacion.cuentaRapida?.id == usuario.id
    val foto by produceState<Bitmap?>(null, usuario?.id, autenticacion.versionFoto) {
        value = usuario?.let { viewModel.fotoActual(it.id) }
    }
    val selectorFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.actualizarFoto(uri) { mensajeFoto = it ?: "Foto guardada." }
    }
    val datos = perfil

    Scaffold(topBar = { AppHeader(titulo = "Mi perfil") }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (datos == null) {
                Text("Inicia sesión para ver tus datos.")
            } else {
                IdentidadPerfil(
                    datos = datos,
                    foto = foto,
                    rol = rolEquipo ?: datos.rol,
                    habilitada = !autenticacion.procesando,
                    mensaje = mensajeFoto,
                    onElegirFoto = {
                        selectorFoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onQuitarFoto = { confirmarQuitarFoto = true }
                )
                ContactoPerfil(datos, mensajeContacto, !autenticacion.procesando, onEditar = {
                    mensajeContacto = null
                    editarContacto = true
                })
                PreferenciasPerfil(
                    notificaciones = notificacionesActivas,
                    onConfigurarAvisos = onConfigurarAvisos,
                    biometria = accesoActivado,
                    procesando = autenticacion.procesando,
                    mensajeBiometria = autenticacion.mensaje,
                    onCambiarBiometria = { activar ->
                        viewModel.limpiarErrores()
                        if (activar) consentimiento = true else viewModel.quitarBiometria()
                    },
                    onBloquear = viewModel::cerrarSesion
                )
                AjustesApariencia()
                HistorialAccesos(viewModel, rolEquipo != null)
            }
            OutlinedButton(
                onClick = onCerrarSesion,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = !autenticacion.procesando,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(20.dp))
                Text("Cerrar sesión", Modifier.padding(start = 8.dp))
            }
        }
    }

    if (consentimiento) {
        var clave by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { consentimiento = false },
            title = { Text("¿Usar biometría para entrar?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Actívala solo en un dispositivo personal. La biometría registrada en Android podrá desbloquear tu cuenta.")
                    CampoContrasena(clave, { clave = it }, "Confirma tu contraseña")
                }
            },
            confirmButton = {
                TextButton(enabled = clave.isNotBlank(), onClick = {
                    consentimiento = false
                    onActivarBiometria(clave)
                }) { Text("Aceptar y activar") }
            },
            dismissButton = { TextButton(onClick = { consentimiento = false }) { Text("Ahora no") } }
        )
    }

    if (confirmarQuitarFoto) {
        AlertDialog(
            onDismissRequest = { confirmarQuitarFoto = false },
            title = { Text("¿Quitar foto de perfil?") },
            text = { Text("Tu perfil volverá a mostrar tus iniciales.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmarQuitarFoto = false
                    viewModel.actualizarFoto(null) { mensajeFoto = it ?: "Foto quitada." }
                }) { Text("Quitar foto") }
            },
            dismissButton = { TextButton(onClick = { confirmarQuitarFoto = false }) { Text("Cancelar") } }
        )
    }

    if (datos != null && editarContacto) {
        EditarContactoDialog(datos, autenticacion.procesando, onCerrar = { editarContacto = false }) { movil, fijo, responder ->
            viewModel.guardarContacto(movil, fijo) { error ->
                responder(error)
                if (error == null) {
                    perfil = viewModel.perfilActual()
                    mensajeContacto = "Contacto actualizado."
                    editarContacto = false
                }
            }
        }
    }
}

@Composable
private fun IdentidadPerfil(
    datos: PerfilUsuarioDemo,
    foto: Bitmap?,
    rol: RolDemo,
    habilitada: Boolean,
    mensaje: String?,
    onElegirFoto: () -> Unit,
    onQuitarFoto: () -> Unit
) {
    var menuFoto by rememberSaveable { mutableStateOf(false) }
    val nombre = listOf(datos.nombre, datos.apellidos).filterNot(String::isBlank).joinToString(" ")
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                AvatarPerfil(nombre, foto, tamano = 60.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(nombre, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    if (datos.cargo.isNotBlank()) {
                        Text(datos.cargo, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Box {
                    IconButton(enabled = habilitada, onClick = {
                        if (foto == null) onElegirFoto() else menuFoto = true
                    }) {
                        Icon(Icons.Outlined.PhotoCamera,
                            contentDescription = if (foto == null) "Añadir foto" else "Opciones de foto")
                    }
                    DropdownMenu(expanded = menuFoto && foto != null, onDismissRequest = { menuFoto = false }) {
                        DropdownMenuItem(text = { Text("Cambiar foto") }, onClick = { menuFoto = false; onElegirFoto() })
                        DropdownMenuItem(text = { Text("Quitar foto") }, onClick = { menuFoto = false; onQuitarFoto() })
                    }
                }
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Group, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(rol.etiqueta, style = MaterialTheme.typography.labelMedium)
                }
            }
            DatoPerfil("RUT ficticio", datos.rut)
            mensaje?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun ContactoPerfil(perfil: PerfilUsuarioDemo, mensaje: String?, habilitado: Boolean, onEditar: () -> Unit) {
    val ubicacion = listOf(perfil.region, perfil.comuna).filterNot(String::isBlank).joinToString(", ")
    TarjetaPerfil {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Datos de contacto", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onEditar, enabled = habilitado) { Text("Editar contacto") }
            }
            DatoPerfil("Celular", perfil.celular)
            if (perfil.fijo.isNotBlank()) DatoPerfil("Fijo", perfil.fijo)
            DatoPerfil("Correo", perfil.correo)
            DatoPerfil("Ubicación", ubicacion)
            mensaje?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        }
    }
}

@Composable
private fun PreferenciasPerfil(
    notificaciones: Boolean,
    onConfigurarAvisos: (Boolean) -> Unit,
    biometria: Boolean,
    procesando: Boolean,
    mensajeBiometria: String?,
    onCambiarBiometria: (Boolean) -> Unit,
    onBloquear: () -> Unit
) {
    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    val gestor = remember(contexto) { NotificationManagerCompat.from(contexto) }
    val configurarAvisos by rememberUpdatedState(onConfigurarAvisos)
    var permisoAndroid by remember(gestor) { mutableStateOf(gestor.areNotificationsEnabled()) }
    var solicitarEnAjustes by rememberSaveable { mutableStateOf(false) }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        permisoAndroid = gestor.areNotificationsEnabled()
        solicitarEnAjustes = !permisoAndroid
        if (concedido && permisoAndroid) configurarAvisos(true)
    }

    LaunchedEffect(ciclo, gestor) {
        ciclo.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            permisoAndroid = gestor.areNotificationsEnabled()
            if (permisoAndroid && solicitarEnAjustes) {
                solicitarEnAjustes = false
                configurarAvisos(true)
            }
        }
    }

    TarjetaPerfil {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Preferencias", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            OpcionPerfil(
                titulo = "Notificaciones",
                icono = Icons.Outlined.Notifications,
                activada = notificaciones && permisoAndroid,
                habilitada = !procesando
            ) { activar ->
                when {
                    !activar -> configurarAvisos(false)
                    permisoAndroid -> configurarAvisos(true)
                    Build.VERSION.SDK_INT >= 33 && !solicitarEnAjustes &&
                        ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED -> permiso.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else -> solicitarEnAjustes = true
                }
            }
            if (solicitarEnAjustes) {
                TextButton(onClick = {
                    contexto.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, contexto.packageName))
                }) { Text("Permitir avisos en ajustes de Android") }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            OpcionPerfil("Acceso biométrico", Icons.Outlined.Fingerprint, biometria, !procesando, onCambiarBiometria)
            if (biometria) {
                TextButton(onClick = onBloquear, enabled = !procesando) { Text("Bloquear aplicación") }
            }
            mensajeBiometria?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun OpcionPerfil(
    titulo: String, icono: ImageVector, activada: Boolean, habilitada: Boolean, onCambio: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value = activada, enabled = habilitada, role = Role.Switch, onValueChange = onCambio)
            .heightIn(min = 52.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icono, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(titulo, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = activada, onCheckedChange = null, enabled = habilitada)
    }
}

@Composable
private fun TarjetaPerfil(contenido: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) { contenido() }
}

@Composable
private fun DatoPerfil(etiqueta: String, valor: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(etiqueta, Modifier.weight(0.34f), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
        Text(valor.ifBlank { "Sin registrar" }, Modifier.weight(0.66f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun EditarContactoDialog(
    perfil: PerfilUsuarioDemo,
    procesando: Boolean,
    onCerrar: () -> Unit,
    onGuardar: (String, String, (String?) -> Unit) -> Unit
) {
    var celular by remember { mutableStateOf(perfil.celular) }
    var fijo by remember { mutableStateOf(perfil.fijo) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!procesando) onCerrar() },
        title = { Text("Editar contacto") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Para cambiar el correo, contacta al administrador del sistema.")
                OutlinedTextField(celular, { celular = it; error = null }, label = { Text("Celular (+569)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                OutlinedTextField(fijo, { fijo = it; error = null }, label = { Text("Fijo opcional (+56)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !procesando, onClick = { onGuardar(celular, fijo) { error = it } }) {
                Text("Guardar contacto")
            }
        },
        dismissButton = { TextButton(enabled = !procesando, onClick = onCerrar) { Text("Cancelar") } }
    )
}

@Composable
internal fun AjustesApariencia() {
    val ajustes = PreferenciasVisuales.current
    val oscuro = ajustes.tema == Tema.OSCURO
    var menuTexto by remember { mutableStateOf(false) }
    TarjetaPerfil {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Apariencia", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            OpcionPerfil(
                titulo = if (oscuro) "Tema oscuro" else "Tema claro",
                icono = if (oscuro) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                activada = oscuro,
                habilitada = true
            ) { activar ->
                ajustes.guardar(if (activar) Tema.OSCURO else Tema.CLARO, ajustes.tamano)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { menuTexto = true }.heightIn(min = 52.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.TextFields, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Tamaño del texto", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Box {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(ajustes.tamano.titulo, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Icon(Icons.Outlined.ArrowDropDown, null, tint = MaterialTheme.colorScheme.primary)
                    }
                    DropdownMenu(expanded = menuTexto, onDismissRequest = { menuTexto = false }) {
                        Tamano.entries.forEach { tamano ->
                            DropdownMenuItem(text = { Text(tamano.titulo) }, onClick = {
                                menuTexto = false
                                ajustes.guardar(ajustes.tema, tamano)
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistorialAccesos(modelo: AuthViewModel, conectado: Boolean) {
    var mostrar by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { mostrar = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Sesiones y dispositivos")
    }
    if (!mostrar) return
    var grupo by remember(conectado) { mutableStateOf(conectado) }
    var accesos by remember { mutableStateOf<List<AccesoEquipo>?>(null) }
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(grupo) {
        error = false
        accesos = null
        try {
            accesos = if (grupo) modelo.historialEquipo() else modelo.historialLocal()
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { error = true }
    }
    AlertDialog(onDismissRequest = { mostrar = false }, title = { Text("Sesiones y dispositivos") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (conectado) TextButton(onClick = { grupo = !grupo }) {
                    Text(if (grupo) "Ver este celular" else "Ver ingresos de la sala")
                }
                Text(if (grupo) "Mis últimos 20 ingresos a la sala" else "Mis últimos 20 ingresos en este celular",
                    style = MaterialTheme.typography.labelLarge)
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when {
                        error -> Text("No se pudo consultar el historial. Comprueba la conexión y la versión del servidor.")
                        accesos == null -> Text("Consultando…")
                        accesos.isNullOrEmpty() -> Text("Aún no hay ingresos guardados desde esta actualización.")
                        else -> accesos.orEmpty().forEach { ingreso ->
                            Column {
                                Text(ingreso.dispositivo, style = MaterialTheme.typography.titleSmall)
                                Text(FechaCmq.conHora(ingreso.fecha), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { mostrar = false }) { Text("Cerrar") } })
}
