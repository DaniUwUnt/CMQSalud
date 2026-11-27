package cl.duoc.cmqsalud.notificaciones

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.flow.first

@Composable
internal fun PermisoInicialAvisos(cuenta: String, avisos: AvisosAndroid, onDecidir: (Boolean) -> Unit) {
    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    var dialogo by rememberSaveable(cuenta) { mutableStateOf(false) }
    var solicitado by rememberSaveable(cuenta) { mutableStateOf(false) }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { aceptado ->
        onDecidir(aceptado && avisos.permitidos())
    }

    LaunchedEffect(cuenta, ciclo) {
        if (avisos.preferenciaGuardada(cuenta) || solicitado) return@LaunchedEffect
        ciclo.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        solicitado = true
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permiso.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            dialogo = true
        }
    }

    if (dialogo) {
        fun elegir(activar: Boolean) {
            dialogo = false
            onDecidir(activar && avisos.permitidos())
        }
        AlertDialog(
            onDismissRequest = { elegir(false) },
            title = { Text("¿Permitir notificaciones?") },
            text = { Text("Recibe mensajes del equipo y avisos documentales. Puedes cambiar tu decisión en Mi perfil.") },
            confirmButton = { TextButton(onClick = { elegir(true) }) { Text("Permitir") } },
            dismissButton = { TextButton(onClick = { elegir(false) }) { Text("Ahora no") } }
        )
    }
}
