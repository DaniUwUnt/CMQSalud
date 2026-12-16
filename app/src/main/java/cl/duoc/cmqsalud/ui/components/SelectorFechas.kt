package cl.duoc.cmqsalud.ui.components

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
internal fun SelectorFechas(
    titulo: String, desde: LocalDate?, hasta: LocalDate? = null, rango: Boolean = false,
    onCerrar: () -> Unit, onAplicar: (LocalDate, LocalDate) -> Unit
) {
    // Material consulta la configuración para meses y días, y los recursos para las acciones.
    val contexto = LocalContext.current
    val original = LocalConfiguration.current
    val configuracion = remember(original) { Configuration(original).apply { setLocale(FechaCmq.idioma) } }
    val localizado = remember(contexto, configuracion) { contexto.createConfigurationContext(configuracion) }
    CompositionLocalProvider(LocalConfiguration provides configuracion, LocalContext provides localizado) {
        SelectorLocalizado(titulo, desde, hasta, rango, onCerrar, onAplicar)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectorLocalizado(
    titulo: String, desde: LocalDate?, hasta: LocalDate?, rango: Boolean,
    onCerrar: () -> Unit, onAplicar: (LocalDate, LocalDate) -> Unit
) {
    val periodo = if (rango) rememberDateRangePickerState(
        initialSelectedStartDateMillis = FechaCmq.aSelector(desde),
        initialSelectedEndDateMillis = FechaCmq.aSelector(hasta),
        yearRange = FechaCmq.anios
    ) else null
    val dia = if (!rango) rememberDatePickerState(
        initialSelectedDateMillis = FechaCmq.aSelector(desde), yearRange = FechaCmq.anios
    ) else null
    val inicioCalendario = FechaCmq.deSelector(periodo?.selectedStartDateMillis ?: dia?.selectedDateMillis)
    val finCalendario = FechaCmq.deSelector(periodo?.selectedEndDateMillis)
    var manual by rememberSaveable { mutableStateOf(false) }
    var textoDesde by rememberSaveable { mutableStateOf("") }
    var textoHasta by rememberSaveable { mutableStateOf("") }
    val inicio = if (manual) FechaCmq.leer(textoDesde) else inicioCalendario
    val fin = if (manual) FechaCmq.leer(textoHasta) else finCalendario
    val invertido = inicio != null && fin != null && fin < inicio
    val valido = inicio != null && !invertido && (!manual || textoHasta.isBlank() || fin != null)

    fun cambiarModo() {
        if (!manual) {
            textoDesde = FechaCmq.paraEscribir(inicioCalendario)
            textoHasta = FechaCmq.paraEscribir(finCalendario)
        } else if (valido) {
            val elegido = FechaCmq.aSelector(inicio)!!
            periodo?.setSelection(elegido, FechaCmq.aSelector(fin))
            periodo?.displayedMonthMillis = elegido
            dia?.selectedDateMillis = elegido
            dia?.displayedMonthMillis = elegido
        }
        manual = !manual
    }

    val selector: @Composable () -> Unit = {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (manual) {
                    Text("Día / mes / año", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                } else {
                    FechaCabecera(if (rango) "Desde" else titulo, inicio, Modifier.weight(1f))
                    if (rango) FechaCabecera("Hasta", fin, Modifier.weight(1f))
                }
                IconButton(onClick = ::cambiarModo) {
                    if (manual) Icon(Icons.Outlined.DateRange, "Ver calendario")
                    else Icon(Icons.Outlined.Edit, "Escribir fecha")
                }
            }
            HorizontalDivider()
            if (manual) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CampoFecha(if (rango) "Desde" else titulo, textoDesde, siguiente = rango) { textoDesde = it }
                    if (rango) {
                        CampoFecha("Hasta (opcional)", textoHasta, invertido = invertido) { textoHasta = it }
                        if (!invertido && textoHasta.isEmpty()) Text("Deja «Hasta» vacío para consultar un solo día.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else if (periodo != null) {
                DateRangePicker(state = periodo, title = null, headline = null, showModeToggle = false,
                    modifier = Modifier.fillMaxSize())
            } else if (dia != null) {
                DatePicker(state = dia, title = null, headline = null, showModeToggle = false,
                    modifier = Modifier.verticalScroll(rememberScrollState()))
            }
        }
    }
    val aplicar = { if (inicio != null && valido) onAplicar(inicio, fin ?: inicio) }
    if (rango) {
        BackHandler(onBack = onCerrar)
        Scaffold(
            modifier = Modifier.imePadding(),
            topBar = { AdminPanelHeader(titulo, "Elige un día o un rango", onCerrar) },
            bottomBar = {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(onClick = onCerrar) { Text("Cancelar") }
                    Button(enabled = valido, onClick = aplicar) { Text("Aplicar") }
                }
            }
        ) { padding -> Box(Modifier.fillMaxSize().padding(padding)) { selector() } }
    } else {
        // El diálogo crea su propia ventana y vuelve a tomar el idioma de Android.
        val configuracion = LocalConfiguration.current
        val contexto = LocalContext.current
        DatePickerDialog(
            onDismissRequest = onCerrar,
            confirmButton = { TextButton(enabled = valido, onClick = aplicar) { Text("Aceptar") } },
            dismissButton = { TextButton(onClick = onCerrar) { Text("Cancelar") } }
        ) {
            CompositionLocalProvider(LocalConfiguration provides configuracion, LocalContext provides contexto) {
                selector()
            }
        }
    }
}

@Composable
private fun FechaCabecera(titulo: String, fecha: LocalDate?, modifier: Modifier) {
    Column(modifier.padding(end = 4.dp)) {
        Text(titulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(fecha?.let(FechaCmq::mostrar) ?: "DD/MM/AAAA", style = MaterialTheme.typography.titleMedium,
            color = if (fecha != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CampoFecha(
    titulo: String, valor: String, siguiente: Boolean = false, invertido: Boolean = false, cambiar: (String) -> Unit
) {
    val error = when {
        invertido -> "La fecha final debe ser igual o posterior al inicio."
        valor.length == 8 && FechaCmq.leer(valor) == null -> "Ingresa una fecha válida entre 1900 y 2100."
        else -> null
    }
    OutlinedTextField(value = valor, onValueChange = { nuevo ->
        val digitos = nuevo.replace("/", "")
        if (digitos.length <= 8 && digitos.all { it in '0'..'9' }) cambiar(digitos)
    }, label = { Text(titulo) }, placeholder = { Text("DD/MM/AAAA") }, modifier = Modifier.fillMaxWidth(),
        singleLine = true, isError = error != null, supportingText = error?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number,
            imeAction = if (siguiente) ImeAction.Next else ImeAction.Done),
        visualTransformation = FormatoConBarras)
}

private object FormatoConBarras : VisualTransformation, OffsetMapping {
    override fun filter(text: AnnotatedString): TransformedText {
        val valor = text.text
        val visible = listOf(valor.take(2), valor.drop(2).take(2), valor.drop(4))
            .filter { it.isNotEmpty() }.joinToString("/")
        return TransformedText(AnnotatedString(visible), this)
    }

    override fun originalToTransformed(offset: Int) = when (offset) {
        in 0..2 -> offset
        in 3..4 -> offset + 1
        else -> offset + 2
    }
    override fun transformedToOriginal(offset: Int) = when (offset) {
        in 0..2 -> offset
        in 3..5 -> offset - 1
        else -> offset - 2
    }
}
