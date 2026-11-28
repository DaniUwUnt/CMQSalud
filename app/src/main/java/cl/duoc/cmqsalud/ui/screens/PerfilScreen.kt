package cl.duoc.cmqsalud.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import cl.duoc.cmqsalud.ui.components.AppHeader
import cl.duoc.cmqsalud.ui.components.AvatarPerfil
import cl.duoc.cmqsalud.data.RolDemo
import cl.duoc.cmqsalud.viewmodel.AuthViewModel

@Composable
fun PerfilScreen(
    viewModel: AuthViewModel, onVolver: () -> Unit, onCerrarSesion: () -> Unit,
    onSeguimiento: () -> Unit, onActivarBiometria: (String) -> Unit,
    notificacionesActivas: Boolean, onConfigurarAvisos: (Boolean) -> Unit,
    rolEquipo: RolDemo? = null
) {
    var perfil by remember { mutableStateOf(viewModel.perfilActual()) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var editar by remember { mutableStateOf(false) }
    var consentimiento by remember { mutableStateOf(false) }
    var confirmarQuitarFoto by remember { mutableStateOf(false) }
    var mensajeFoto by remember { mutableStateOf<String?>(null) }
    val autenticacion by viewModel.estado.collectAsStateWithLifecycle()
    val usuario = autenticacion.usuario
    val accesoActivado = usuario != null && autenticacion.cuentaRapida?.id == usuario.id
    val foto by produceState<Bitmap?>(null, usuario?.id, autenticacion.versionFoto) {
        value = usuario?.let { viewModel.fotoActual(it.id) }
    }
    val selectorFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.actualizarFoto(uri) { mensajeFoto = it ?: "Foto guardada." }
    }
    Scaffold(topBar = {
        AppHeader(titulo = "Mi perfil", subtitulo = "Datos de cuenta · Entorno de prueba",
            accion = {
                IconButton(onClick = onCerrarSesion) {
                    Icon(Icons.Outlined.Logout, contentDescription = "Cerrar sesión")
                }
            })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Capturar el estado delegado en una variable local inmutable permite
            // acceder a sus propiedades sin errores de smart cast.
            val datosPerfil = perfil
            if (datosPerfil == null) {
                Text("Inicia sesión para ver los datos de tu perfil.")
            } else {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AvatarPerfil(usuario?.nombre ?: datosPerfil.nombre, foto, tamano = 64.dp)
                            Column(Modifier.weight(1f)) {
                                Text(usuario?.nombre ?: datosPerfil.nombre, style = MaterialTheme.typography.titleLarge)
                                if (datosPerfil.cargo.isNotBlank()) Text(datosPerfil.cargo)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(enabled = !autenticacion.procesando, onClick = {
                                selectorFoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }) { Text(if (foto == null) "Añadir foto" else "Cambiar foto") }
                            if (foto != null) TextButton(enabled = !autenticacion.procesando,
                                onClick = { confirmarQuitarFoto = true }) { Text("Quitar foto") }
                        }
                        mensajeFoto?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        Text("Nombre(s): ${datosPerfil.nombre}")
                        TextoPerfil("Apellidos", datosPerfil.apellidos)
                        TextoPerfil("RUT ficticio", datosPerfil.rut)
                        Text("Correo: ${datosPerfil.correo}")
                        TextoPerfil("Celular", datosPerfil.celular)
                        TextoPerfil("Fijo", datosPerfil.fijo)
                        TextoPerfil("Región", datosPerfil.region)
                        TextoPerfil("Comuna", datosPerfil.comuna)
                        Text("Rol: ${(rolEquipo ?: datosPerfil.rol).etiqueta}", color = MaterialTheme.colorScheme.primary)
                    }
                }
                PreferenciasNotificaciones(notificacionesActivas, onConfigurarAvisos)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Acceso biométrico", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (accesoActivado) "Activado en este dispositivo. Puedes bloquear la app y volver con tu biometría."
                            else "Puedes usar la huella u otra biometría compatible de tu dispositivo para entrar más rápido.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (accesoActivado) {
                            OutlinedButton(onClick = viewModel::cerrarSesion, enabled = !autenticacion.procesando,
                                modifier = Modifier.fillMaxWidth()) { Text("Bloquear aplicación") }
                            TextButton(onClick = viewModel::quitarBiometria, enabled = !autenticacion.procesando) {
                                Text("Desactivar acceso biométrico")
                            }
                        } else {
                            OutlinedButton(onClick = { viewModel.limpiarErrores(); consentimiento = true },
                                enabled = !autenticacion.procesando, modifier = Modifier.fillMaxWidth()) {
                                Text("Activar acceso biométrico")
                            }
                        }
                        autenticacion.mensaje?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                OutlinedButton(onClick = { editar = true }, modifier = Modifier.fillMaxWidth()) { Text("Editar contacto") }
                OutlinedButton(onClick = onSeguimiento, modifier = Modifier.fillMaxWidth()) { Text("Ver seguimiento y avisos") }
                mensaje?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                Text("Las cuentas antiguas pueden tener datos pendientes. Usa información ficticia en el piloto.",
                    style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = onVolver, modifier = Modifier.fillMaxWidth()) { Text("Volver al inicio") }
        }
    }
    if (consentimiento) {
        var clave by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { consentimiento = false },
            title = { Text("¿Usar biometría para entrar?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Actívala solo en un dispositivo personal. Cualquier biometría compatible registrada en Android podría desbloquear esta cuenta. Puedes desactivarla cuando quieras.")
                    OutlinedTextField(clave, { clave = it }, label = { Text("Confirma tu contraseña") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true)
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
    val actual = perfil
    if (actual != null && editar) {
        var celular by remember { mutableStateOf(actual.celular) }
        var fijo by remember { mutableStateOf(actual.fijo) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { if (!autenticacion.procesando) editar = false },
            title = { Text("Editar contacto") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("Para cambiar el correo de ingreso, contacta al administrador del sistema.")
                    OutlinedTextField(celular, { celular = it; error = null },
                        label = { Text("Celular (+569)") }, singleLine = true)
                    OutlinedTextField(fijo, { fijo = it; error = null },
                        label = { Text("Fijo opcional (+56)") }, singleLine = true)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !autenticacion.procesando, onClick = {
                    viewModel.guardarContacto(celular, fijo) { respuesta ->
                        error = respuesta
                        if (respuesta == null) {
                            perfil = viewModel.perfilActual()
                            mensaje = "Contacto actualizado."
                            editar = false
                        }
                    }
                }) { Text("Guardar contacto") }
            },
            dismissButton = { TextButton(enabled = !autenticacion.procesando, onClick = { editar = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun PreferenciasNotificaciones(activas: Boolean, onCambio: (Boolean) -> Unit) {
    val context = LocalContext.current
    var revisarPermiso by remember { mutableStateOf(false) }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        revisarPermiso = !concedido
        if (concedido) onCambio(true)
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Notificaciones", style = MaterialTheme.typography.titleMedium)
            Text("Recibe avisos de mensajes nuevos y novedades documentales. En segundo plano, Android puede demorar la entrega.",
                style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                if (activas) {
                    onCambio(false)
                    revisarPermiso = false
                } else if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    permiso.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                    onCambio(true)
                    revisarPermiso = false
                } else {
                    revisarPermiso = true
                }
            }) { Text(if (activas) "Desactivar notificaciones" else "Activar notificaciones") }
            if (revisarPermiso) {
                Text("Permite los avisos de CMQ Salud en los ajustes de Android.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }) { Text("Abrir ajustes de notificaciones") }
            }
        }
    }
}

@Composable
private fun TextoPerfil(titulo: String, valor: String) {
    Text("$titulo: ${valor.ifBlank { "Pendiente (cuenta anterior)" }}")
}
