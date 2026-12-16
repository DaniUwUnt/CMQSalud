package cl.duoc.cmqsalud.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme

private val CMQColorScheme = lightColorScheme(
    primary = CMQTurquesa,
    onPrimary = CMQSuperficie,
    primaryContainer = CMQCielo,
    onPrimaryContainer = CMQAzulProfundo,
    secondary = CMQVerdeSalud,
    onSecondary = CMQSuperficie,
    secondaryContainer = CMQContenedor,
    tertiary = CMQAzulProfundo,
    background = CMQFondo,
    onBackground = CMQTexto,
    surface = CMQSuperficie,
    onSurface = CMQTexto,
    surfaceVariant = CMQContenedor,
    onSurfaceVariant = CMQTextoSuave,
    surfaceContainerLow = Color(0xFFEDF5F5), surfaceContainer = Color(0xFFE7F1F1),
    surfaceContainerHigh = Color(0xFFE4EFEF), surfaceContainerHighest = Color(0xFFE3EEEE),
    outline = CMQTextoSuave
)

private val Noche = darkColorScheme(
    primary = Color(0xFF70DAD3), onPrimary = Color(0xFF003735),
    primaryContainer = Color(0xFF114A50), onPrimaryContainer = Color(0xFFAFF7F2),
    secondary = Color(0xFF8DD4C3), onSecondary = Color(0xFF00382F),
    secondaryContainer = Color(0xFF203F46), onSecondaryContainer = Color(0xFFC8ECEB),
    background = Color(0xFF0B191F), onBackground = Color(0xFFE2F2F5),
    surface = Color(0xFF102127), onSurface = Color(0xFFE2F2F5),
    surfaceVariant = Color(0xFF22373E), onSurfaceVariant = Color(0xFFB5CDD1),
    surfaceContainerLow = Color(0xFF172B31), surfaceContainer = Color(0xFF1B3037),
    surfaceContainerHigh = Color(0xFF223941), surfaceContainerHighest = Color(0xFF263F45),
    outline = Color(0xFF92ADB1)
)

internal enum class Tema(val titulo: String) { SISTEMA("Sistema"), CLARO("Claro"), OSCURO("Oscuro") }
internal enum class Tamano(val titulo: String, val factor: Float) {
    NORMAL("Normal", 1f), GRANDE("Grande", 1.15f), EXTRA("Muy grande", 1.3f)
}

@Stable
internal class Apariencia(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("apariencia", Context.MODE_PRIVATE)
    var tema by mutableStateOf(Tema.entries.getOrNull(prefs.getInt("tema", 0)) ?: Tema.SISTEMA)
        private set
    var tamano by mutableStateOf(Tamano.entries.getOrNull(prefs.getInt("texto", 0)) ?: Tamano.NORMAL)
        private set

    fun guardar(modo: Tema, texto: Tamano) {
        tema = modo
        tamano = texto
        prefs.edit().putInt("tema", modo.ordinal).putInt("texto", texto.ordinal).apply()
    }
}

internal val PreferenciasVisuales = staticCompositionLocalOf<Apariencia> { error("Falta el tema de CMQ") }

@Composable
internal fun temaOscuro() = MaterialTheme.colorScheme.surface.luminance() < 0.35f

@Composable
fun CMQSaludTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val ajustes = remember(context) { Apariencia(context) }
    val oscuro = when (ajustes.tema) {
        Tema.SISTEMA -> isSystemInDarkTheme()
        Tema.CLARO -> false
        Tema.OSCURO -> true
    }
    val base = LocalDensity.current
    val densidad = Density(base.density, base.fontScale * ajustes.tamano.factor)
    CompositionLocalProvider(PreferenciasVisuales provides ajustes, LocalDensity provides densidad) {
        MaterialTheme(colorScheme = if (oscuro) Noche else CMQColorScheme, content = content)
    }
}
