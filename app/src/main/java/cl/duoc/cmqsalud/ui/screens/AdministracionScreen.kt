package cl.duoc.cmqsalud.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.duoc.cmqsalud.data.ConfiguracionServidor
import cl.duoc.cmqsalud.data.CuentaAdministrable
import cl.duoc.cmqsalud.data.DatosOficialesCuenta
import androidx.compose.material3.Button
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import cl.duoc.cmqsalud.data.RolDemo
import cl.duoc.cmqsalud.model.RegionesComunasChile
import cl.duoc.cmqsalud.ui.components.AdminPanelHeader
import cl.duoc.cmqsalud.viewmodel.AccionAdmin
import cl.duoc.cmqsalud.viewmodel.AuthViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class ConfirmacionAdmin(val cuenta: CuentaAdministrable, val accion: AccionAdmin)

@Composable
fun AdministracionScreen(viewModel: AuthViewModel, onVolver: () -> Unit, onAbrirAuditoria: () -> Unit, onCrearCuenta: () -> Unit) {
    val autenticacion by viewModel.estado.collectAsStateWithLifecycle()
    val admin by viewModel.administracion.collectAsStateWithLifecycle()
    val seleccion by viewModel.servidorEquipo.collectAsStateWithLifecycle()
    val servidor = seleccion.url
    var busqueda by rememberSaveable { mutableStateOf("") }
    var verActividad by rememberSaveable { mutableStateOf(false) }
    var confirmacion by remember { mutableStateOf<ConfirmacionAdmin?>(null) }

    var editarPermisos by remember { mutableStateOf<CuentaAdministrable?>(null) }
    var editarCorreo by remember { mutableStateOf<CuentaAdministrable?>(null) }
    var editarDatos by remember { mutableStateOf<CuentaAdministrable?>(null) }
    var publicarCuentas by remember { mutableStateOf(false) }

    LaunchedEffect(autenticacion.usuario?.correo, servidor) { viewModel.actualizarCuentasAdmin() }
    val correoActual = autenticacion.usuario?.correo
    val cuentas = admin.cuentas.filter {
        busqueda.isBlank() || it.nombre.contains(busqueda, ignoreCase = true) ||
            it.correo.contains(busqueda, ignoreCase = true)
    }

    Scaffold(topBar = {
        AdminPanelHeader("Administración", "Cuentas y permisos · Piloto académico", onVolver)
    }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("Resumen de cuentas", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ResumenAdmin("Total", admin.cuentas.size, Modifier.weight(1f))
                    ResumenAdmin("Habilitadas", admin.cuentas.count { it.habilitada }, Modifier.weight(1f))
                    ResumenAdmin("Admin", admin.cuentas.count { it.rol == RolDemo.ADMINISTRADOR }, Modifier.weight(1f))
                }
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onAbrirAuditoria),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.Shield, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text("Auditoría operativa", style = MaterialTheme.typography.titleMedium)
                            Text("Actividad y responsables",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Outlined.ChevronRight, contentDescription = null)
                    }
                }
            }
            item {
                Button(onClick = onCrearCuenta, modifier = Modifier.fillMaxWidth()) { Text("Crear cuenta") }
                if (servidor.isNotBlank()) {
                    if (admin.pendientes.isNotEmpty()) {
                        Text("Pendientes de publicar · ${admin.pendientes.size}", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp))
                        Text("Los bloqueos y permisos se aplican en la sala cuando el servidor confirma la publicación.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(onClick = { publicarCuentas = true }, enabled = !admin.procesando,
                        modifier = Modifier.fillMaxWidth()) { Text("Publicar cuentas en Equipo") }
                }
                Text("Usuarios registrados", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold)
                Text("Busca una cuenta y abre sus opciones solo cuando necesites administrarla.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = busqueda,
                    onValueChange = { busqueda = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (busqueda.isNotEmpty()) IconButton(onClick = { busqueda = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Limpiar búsqueda")
                        }
                    },
                    placeholder = { Text("Nombre o correo") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                Text("${cuentas.size} cuenta(s) encontrada(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp))
            }
            admin.mensaje?.let { mensaje ->
                item {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp)) {
                        Text(mensaje, Modifier.fillMaxWidth().padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (cuentas.isEmpty()) {
                item {
                    Surface(shape = RoundedCornerShape(14.dp), tonalElevation = 1.dp) {
                        Text("No hay cuentas que coincidan con la búsqueda.",
                            Modifier.fillMaxWidth().padding(20.dp),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            items(cuentas, key = { it.correo }) { cuenta ->
                CuentaAdminCard(
                    cuenta = cuenta,
                    pendiente = cuenta.correo in admin.pendientes,
                    esPropia = cuenta.correo == correoActual,
                    procesando = admin.procesando,
                    onAccion = { confirmacion = ConfirmacionAdmin(cuenta, it) },
                    onEditarPermisos = { editarPermisos = cuenta },
                    onEditarCorreo = { editarCorreo = cuenta },
                    onEditarDatos = { editarDatos = cuenta }
                )
            }
            item {
                HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                TextButton(onClick = { verActividad = !verActividad }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.History, contentDescription = null)
                    Text(if (verActividad) "  Ocultar historial de cuentas"
                         else "  Ver historial de cuentas (${admin.auditoria.size})")
                }
                if (verActividad) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 6.dp)) {
                        if (admin.auditoria.isEmpty()) {
                            Text("Todavía no hay acciones registradas.")
                        } else {
                            admin.auditoria.take(10).forEach { evento ->
                                val fecha = remember(evento.fecha) {
                                    SimpleDateFormat("dd/MM HH:mm", Locale("es", "CL")).format(Date(evento.fecha))
                                }
                                Text("$fecha · ${evento.descripcion}",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Text("Historial local de demostración; no es una bitácora institucional.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    confirmacion?.let { pendiente ->
        AlertDialog(
            onDismissRequest = { confirmacion = null },
            title = { Text(tituloAccion(pendiente.accion)) },
            text = {
                Text("¿Confirmas el cambio de estado de la cuenta de ${pendiente.cuenta.nombre}?")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.ejecutarAccionAdmin(pendiente.cuenta.correo, pendiente.accion)
                    confirmacion = null
                }, enabled = !admin.procesando) {
                    Text("Confirmar")
                }
            },
            dismissButton = { TextButton(onClick = { confirmacion = null }) { Text("Cancelar") } }
        )
    }
    editarPermisos?.let { cuenta ->
        var seleccion by remember(cuenta.correo) { mutableStateOf(PermisosCuenta(
            cuenta.rol, cuenta.unidad, cuenta.contrato, cuenta.accesoSensible, cuenta.cargo
        )) }
        var mensaje by remember(cuenta.correo) { mutableStateOf<String?>(null) }
        val procesando = autenticacion.procesando
        AlertDialog(
            onDismissRequest = { if (!procesando) editarPermisos = null },
            title = { Text("Editar permisos") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(cuenta.nombre)
                    CamposPermisos(seleccion) { seleccion = it; mensaje = null }
                    mensaje?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !procesando, onClick = {
                    viewModel.cambiarPermisos(cuenta.correo, seleccion.rol, seleccion.unidad, seleccion.contrato,
                        seleccion.sensible, seleccion.cargo) { error -> if (error == null) editarPermisos = null else mensaje = error }
                }) { Text("Guardar permisos") }
            },
            dismissButton = { TextButton(enabled = !procesando, onClick = { editarPermisos = null }) { Text("Cancelar") } }
        )
    }

    if (publicarCuentas) {
        var codigo by remember { mutableStateOf("") }
        var enviado by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!admin.procesando) publicarCuentas = false },
            title = { Text("Publicar cuentas del piloto") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Publica perfiles, permisos y verificadores de contraseña en ${java.net.URI(servidor).host}.")
                    if (ConfiguracionServidor.esSalaPublicaDePrueba(servidor)) {
                        Text("La sala pública admite correos de prueba, como usuario@cmq.test. Publica las cuentas que registraste en la sala privada del equipo.")
                    }
                    Text("Cada persona podrá ingresar con el correo y la contraseña de su cuenta publicada.")
                    OutlinedTextField(codigo, { codigo = it }, label = { Text("Código privado de administración") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    if (enviado) admin.mensaje?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = codigo.isNotBlank() && !admin.procesando, onClick = {
                    enviado = true
                    viewModel.publicarCuentasEnEquipo(codigo) { publicarCuentas = false }
                }) { Text(if (admin.procesando) "Publicando…" else "Publicar") }
            },
            dismissButton = {
                TextButton(enabled = !admin.procesando, onClick = { publicarCuentas = false }) { Text("Cancelar") }
            }
        )
    }

    editarCorreo?.let { cuenta ->
        var correo by remember(cuenta.correo) { mutableStateOf(cuenta.correo) }
        var error by remember(cuenta.correo) { mutableStateOf<String?>(null) }
        val procesando = autenticacion.procesando
        AlertDialog(
            onDismissRequest = { if (!procesando) editarCorreo = null },
            title = { Text("Cambiar correo de ingreso") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(cuenta.nombre)
                    OutlinedTextField(correo, { correo = it; error = null },
                        label = { Text("Correo de ingreso") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), singleLine = true)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !procesando && correo.isNotBlank(), onClick = {
                    viewModel.cambiarCorreo(cuenta.correo, correo) { resultado ->
                        if (resultado == null) {
                            if (busqueda.equals(cuenta.correo, ignoreCase = true)) busqueda = correo.trim()
                            editarCorreo = null
                        } else error = resultado
                    }
                }) { Text("Guardar correo") }
            },
            dismissButton = { TextButton(enabled = !procesando, onClick = { editarCorreo = null }) { Text("Cancelar") } }
        )
    }
    editarDatos?.let { cuenta ->
        EditarDatosCuenta(cuenta, autenticacion.procesando, onCerrar = { editarDatos = null }) { datos, resultado ->
            viewModel.actualizarDatosOficiales(cuenta.correo, datos, resultado)
        }
    }
}

@Composable
private fun EditarDatosCuenta(
    cuenta: CuentaAdministrable,
    procesando: Boolean,
    onCerrar: () -> Unit,
    onGuardar: (DatosOficialesCuenta, (String?) -> Unit) -> Unit
) {
    val original = cuenta.datos
    var nombres by rememberSaveable { mutableStateOf(original.nombres) }
    var paterno by rememberSaveable { mutableStateOf(original.apellidoPaterno) }
    var materno by rememberSaveable { mutableStateOf(original.apellidoMaterno) }
    var rut by rememberSaveable { mutableStateOf(original.rut) }
    var region by rememberSaveable { mutableStateOf(original.region) }
    var comuna by rememberSaveable { mutableStateOf(original.comuna) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val datos = original.copy(nombres = nombres, apellidoPaterno = paterno, apellidoMaterno = materno,
        rut = rut, region = region, comuna = comuna)
    AlertDialog(
        onDismissRequest = { if (!procesando) onCerrar() },
        title = { Text("Editar datos de la cuenta") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(cuenta.correo, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(nombres, { nombres = it; error = null }, label = { Text("Nombres") },
                    enabled = !procesando, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(paterno, { paterno = it; error = null }, label = { Text("Apellido paterno") },
                    enabled = !procesando, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(materno, { materno = it; error = null }, label = { Text("Apellido materno") },
                    enabled = !procesando, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(rut, { rut = it; error = null }, label = { Text("RUT ficticio") },
                    enabled = !procesando, singleLine = true, modifier = Modifier.fillMaxWidth())
                SelectorUbicacion(region, "Región", RegionesComunasChile.regiones, error = null,
                    habilitado = !procesando, onSeleccion = {
                        if (region != it) { region = it; comuna = "" }
                        error = null
                    })
                SelectorUbicacion(comuna, "Comuna", RegionesComunasChile.comunasDe(region), error = null,
                    habilitado = !procesando && region.isNotBlank(), onSeleccion = { comuna = it; error = null })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !procesando && datos != original, onClick = {
                onGuardar(datos) { resultado ->
                    if (resultado == null) onCerrar() else error = resultado
                }
            }) { Text("Guardar datos") }
        },
        dismissButton = { TextButton(enabled = !procesando, onClick = onCerrar) { Text("Cancelar") } }
    )
}

@Composable
private fun ResumenAdmin(etiqueta: String, valor: Int, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp), tonalElevation = 1.dp) {
        Column(Modifier.padding(vertical = 14.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$valor", style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text(etiqueta, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun CuentaAdminCard(
    cuenta: CuentaAdministrable,
    pendiente: Boolean,
    esPropia: Boolean,
    procesando: Boolean,
    onAccion: (AccionAdmin) -> Unit,
    onEditarPermisos: () -> Unit,
    onEditarCorreo: () -> Unit,
    onEditarDatos: () -> Unit
) {
    var expandida by rememberSaveable(cuenta.correo) { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val iniciales = cuenta.nombre.split(" ").filter { it.isNotBlank() }
                    .take(2).map { it.first().uppercaseChar() }.joinToString("")
                Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Text(iniciales.ifBlank { "U" }, color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text(cuenta.nombre, style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(cuenta.correo, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                EtiquetaCuenta(cuenta.rol.etiqueta)
                EtiquetaCuenta(if (cuenta.habilitada) "Habilitada" else "Bloqueada")
                if (esPropia) EtiquetaCuenta("Tú")
            }
            if (pendiente) Text("Pendiente de publicar en Equipo", color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelMedium)
            if (cuenta.cargo.isNotBlank()) Text(cuenta.cargo, style = MaterialTheme.typography.bodyMedium)
            if (esPropia) {
                Text("Tu correo y tus permisos están protegidos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onEditarDatos, enabled = !procesando) { Text("Editar datos") }
            } else {
                TextButton(onClick = { expandida = !expandida }, enabled = !procesando) {
                    Text(if (expandida) "Ocultar opciones" else "Administrar esta cuenta")
                }
                if (expandida) {
                    HorizontalDivider()
                    if (cuenta.unidad.isNotBlank()) Text("Unidad: ${cuenta.unidad}")
                    Text("Contrato: ${cuenta.contrato.etiqueta}")
                    if (cuenta.accesoSensible) Text("Acceso a sensibles autorizado")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { onAccion(if (cuenta.habilitada)
                                AccionAdmin.DESHABILITAR else AccionAdmin.REACTIVAR) },
                            enabled = !procesando, modifier = Modifier.weight(1f)
                        ) { Text(if (cuenta.habilitada) "Bloquear" else "Reactivar") }
                        OutlinedButton(onClick = onEditarPermisos, enabled = !procesando,
                            modifier = Modifier.weight(1f)) { Text("Editar permisos") }
                    }
                    TextButton(onClick = onEditarCorreo, enabled = !procesando) { Text("Cambiar correo") }
                    TextButton(onClick = onEditarDatos, enabled = !procesando) { Text("Editar datos") }
                }
            }
        }
    }
}

@Composable
private fun EtiquetaCuenta(etiqueta: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(30.dp)) {
        Text(etiqueta, Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.labelSmall)
    }
}

private fun tituloAccion(accion: AccionAdmin): String = when (accion) {
    AccionAdmin.DESHABILITAR -> "Bloquear cuenta"
    AccionAdmin.REACTIVAR -> "Reactivar cuenta"
}
