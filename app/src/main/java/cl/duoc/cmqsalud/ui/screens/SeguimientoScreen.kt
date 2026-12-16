package cl.duoc.cmqsalud.ui.screens

import cl.duoc.cmqsalud.model.LecturaAvisos
import cl.duoc.cmqsalud.ui.components.IndicadorPlazo
import cl.duoc.cmqsalud.ui.components.diaActual
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.duoc.cmqsalud.data.RolDemo
import cl.duoc.cmqsalud.model.FiltroSeguimiento
import cl.duoc.cmqsalud.model.GestionDocumento
import cl.duoc.cmqsalud.model.ReglasRevision
import cl.duoc.cmqsalud.ui.components.AdminPanelHeader
import cl.duoc.cmqsalud.viewmodel.AuthViewModel
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModel
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date

private enum class SeccionSeguimiento(val etiqueta: String, val vacio: String) {
    REVISAR("Por revisar", "No tienes documentos por revisar."),
    PLAZOS("Plazos", "No hay documentos con plazos para atender."),
    AVISOS("Avisos", "No tienes avisos."),
    MOVIMIENTOS("Movimientos", "Todavía no hay movimientos de documentos."),
    CORRECCIONES("Correcciones", "Todavía no hay correcciones documentales."),
    RESULTADOS("Resultados", "Todavía no hay decisiones sobre tus documentos.")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeguimientoScreen(
    cuenta: String,
    idDocumental: String,
    rol: RolDemo,
    authViewModel: AuthViewModel,
    documentos: DocumentoViewModel,
    onDocumento: (Int) -> Unit,
    onVolver: () -> Unit
) {
    val pendientes by documentos.documentosPorRevisar.collectAsStateWithLifecycle(initialValue = emptyList())
    val movimientos by documentos.movimientos.collectAsStateWithLifecycle(initialValue = emptyList())
    val correcciones by documentos.seguimiento.collectAsStateWithLifecycle(initialValue = emptyList())
    val decisiones by documentos.decisionesDocumento.collectAsStateWithLifecycle(initialValue = emptyList())
    val disponibles by documentos.documentos.collectAsStateWithLifecycle(initialValue = emptyList())
    val puedeRevisar = rol in setOf(RolDemo.JEFATURA, RolDemo.RECURSOS_HUMANOS)
    val puedeVerPlazos = rol != RolDemo.ADMINISTRADOR
    val secciones = SeccionSeguimiento.entries.filter { it != SeccionSeguimiento.PLAZOS || puedeVerPlazos }
    var seccion by rememberSaveable {
        mutableStateOf(if (puedeRevisar) SeccionSeguimiento.REVISAR else SeccionSeguimiento.MOVIMIENTOS)
    }
    val avisos by remember(documentos, idDocumental) { documentos.avisosDocumentales(idDocumental) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val lectura by authViewModel.lecturaAvisos.collectAsStateWithLifecycle(initialValue = LecturaAvisos())
    val noLeidos = avisos.count(lectura::pendiente)
    val hoy = diaActual()
    var calendario by rememberSaveable { mutableStateOf(false) }
    var mes by rememberSaveable { mutableStateOf(LocalDate.ofEpochDay(hoy).withDayOfMonth(1).toEpochDay()) }
    var diaElegido by rememberSaveable { mutableStateOf<Long?>(null) }
    val consultas = SeccionSeguimiento.entries.map { rememberSaveable { mutableStateOf("") } }
    val rangos = SeccionSeguimiento.entries.map { rememberSaveable { mutableStateOf<Pair<Long, Long>?>(null) } }
    var busqueda by consultas[seccion.ordinal]
    var periodo by rangos[seccion.ordinal]
    var elegirFechas by rememberSaveable { mutableStateOf(false) }
    val desde = periodo?.first?.let(LocalDate::ofEpochDay)
    val hasta = periodo?.second?.let(LocalDate::ofEpochDay)
    val filtro = remember(busqueda, desde, hasta) { FiltroSeguimiento(busqueda, desde, hasta) }
    val filtrando = busqueda.isNotBlank() || desde != null
    val lista = rememberLazyListState()
    val ambito = rememberCoroutineScope()
    val foco = LocalFocusManager.current
    fun volverAlInicioDeLista() { ambito.launch { lista.scrollToItem(0) } }
    fun actualizarPeriodo(nuevo: Pair<Long, Long>?) {
        periodo = nuevo
        if (seccion == SeccionSeguimiento.PLAZOS) {
            diaElegido = null
            nuevo?.let { mes = LocalDate.ofEpochDay(it.first).withDayOfMonth(1).toEpochDay() }
        }
        volverAlInicioDeLista()
    }

    fun abrirEvento(id: Int, fechaEvento: Long?, plazo: Boolean = false) {
        avisos.firstOrNull {
            it.documentoId == id && if (plazo) it.clave.substringAfterLast('/').startsWith("plazo-")
            else it.fecha == fechaEvento && !it.clave.substringAfterLast('/').startsWith("plazo-")
        }?.let { authViewModel.marcarAvisoVisto(cuenta, it.identidad) }
        onDocumento(id)
    }

    if (elegirFechas) {
        ElegirFechasSeguimiento(desde, hasta, onCerrar = { elegirFechas = false }) { inicio, fin ->
            actualizarPeriodo(inicio.toEpochDay() to fin.toEpochDay())
            elegirFechas = false
        }
        return
    }

    Scaffold(topBar = { AdminPanelHeader("Seguimiento y avisos", "Solicitudes y resultados", onVolver) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SecondaryScrollableTabRow(selectedTabIndex = secciones.indexOf(seccion).coerceAtLeast(0), edgePadding = 0.dp) {
                secciones.forEach { opcion ->
                    Tab(
                        selected = seccion == opcion,
                        onClick = {
                            foco.clearFocus()
                            seccion = opcion
                            volverAlInicioDeLista()
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (opcion == SeccionSeguimiento.AVISOS && noLeidos > 0) "Avisos ($noLeidos)" else opcion.etiqueta, modifier = Modifier.padding(horizontal = 6.dp),
                            style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = busqueda,
                    onValueChange = { busqueda = it; volverAlInicioDeLista() },
                    modifier = Modifier.weight(1f),
                    label = { Text("Buscar por nombre") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (busqueda.isNotEmpty()) IconButton(onClick = {
                            busqueda = ""
                            volverAlInicioDeLista()
                        }) { Icon(Icons.Outlined.Close, contentDescription = "Limpiar búsqueda") }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { foco.clearFocus() })
                )
                OutlinedButton(onClick = { foco.clearFocus(); elegirFechas = true }) {
                    Icon(Icons.Outlined.DateRange, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                    Text("Fechas")
                }
            }
            if (desde != null) {
                val formato = DateTimeFormatter.ofPattern("dd/MM/yyyy")
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    val rango = if (hasta == null || desde == hasta) desde.format(formato)
                    else "${desde.format(formato)} – ${hasta.format(formato)}"
                    Text(rango, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = { actualizarPeriodo(null) }) { Text("Quitar fechas") }
                }
            }

            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                state = lista,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val vacio = if (filtrando) "No hay registros que coincidan con los filtros." else seccion.vacio
                when (seccion) {
                    SeccionSeguimiento.AVISOS -> {
                        val porId = disponibles.associateBy { it.id }
                        val visibles = avisos.sortedByDescending { it.fecha }.filter { aviso ->
                            val doc = porId[aviso.documentoId]
                            filtro.coincideNombre(aviso.mensaje, doc?.nombre.orEmpty(), doc?.funcionario.orEmpty()) &&
                                filtro.coincideFecha(aviso.fecha)
                        }
                        if (visibles.isEmpty()) item { Text(vacio) }
                        items(visibles, key = { "aviso_${it.identidad}" }) { aviso ->
                            val doc = porId[aviso.documentoId]
                            val pendiente = lectura.pendiente(aviso)
                            val leer = { authViewModel.marcarAvisoVisto(cuenta, aviso.identidad) }
                            RegistroSeguimiento(doc?.nombre ?: "Movimiento documental", aviso.mensaje,
                                fecha(aviso.fecha), abrir = { leer(); doc?.let { onDocumento(it.id) }; Unit }) {
                                if (pendiente) TextButton(onClick = leer) { Text("Marcar como leído") }
                                else Text("Leído", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    SeccionSeguimiento.REVISAR -> {
                        val visibles = pendientes.filter {
                            filtro.coincideNombre(it.nombre, it.funcionario) && filtro.coincideFecha(it.fechaCarga)
                        }
                        if (visibles.isEmpty()) item { Text(vacio) }
                        items(visibles, key = { "pendiente_${it.id}" }) { documento ->
                            RegistroSeguimiento(documento.nombre, "${documento.tipo} · Pendiente de revisión",
                                "Registrado el ${fecha(documento.fechaCarga)}", abrir = { abrirEvento(documento.id, documento.fechaCarga) })
                        }
                    }
                    SeccionSeguimiento.MOVIMIENTOS -> {
                        val visibles = movimientos.filter { filtro.coincideNombre(it.nombre) && filtro.coincideFecha(it.fecha) }
                        if (visibles.isEmpty()) item { Text(vacio) }
                        items(visibles, key = { "movimiento_${it.id}" }) { movimiento ->
                            RegistroSeguimiento(movimiento.nombre, movimiento.mensaje, fecha(movimiento.fecha),
                                abrir = if (movimiento.disponible) ({ abrirEvento(movimiento.documentoId, movimiento.fecha) }) else null)
                        }
                    }
                    SeccionSeguimiento.CORRECCIONES -> {
                        val visibles = correcciones.filter { (documento, cambio) ->
                            filtro.coincideNombre(cambio.propuesta.nombre, documento.nombre, cambio.anterior.nombre) &&
                                (filtro.coincideFecha(cambio.fechaSolicitud) || cambio.fechaRevision?.let(filtro::coincideFecha) == true)
                        }
                        if (visibles.isEmpty()) item { Text(vacio) }
                        items(visibles, key = { "correccion_${it.cambio.id}" }) { (documento, cambio) ->
                            val estado = if (cambio.estado == ReglasRevision.PENDIENTE) "Pendiente de revisión"
                            else "Resultado: ${cambio.estado}"
                            RegistroSeguimiento(cambio.propuesta.nombre, estado,
                                "Solicitó ${cambio.solicitanteNombre} · ${fecha(cambio.fechaSolicitud)}",
                                abrir = { abrirEvento(documento.id, cambio.fechaRevision ?: cambio.fechaSolicitud) }) {
                                cambio.fechaRevision?.let { Text("Revisó ${cambio.revisorNombre} · ${fecha(it)}") }
                                if (cambio.motivo.isNotBlank()) Text("Motivo: ${cambio.motivo}")
                            }
                        }
                    }
                    SeccionSeguimiento.RESULTADOS -> {
                        val visibles = decisiones.filter {
                            filtro.coincideNombre(it.nombre, it.funcionario) &&
                                filtro.coincideFecha(it.fechaRevision ?: it.fechaModificacion)
                        }
                        if (visibles.isEmpty()) item { Text(vacio) }
                        items(visibles, key = { "resultado_${it.id}" }) { documento ->
                            val revision = documento.fechaRevision?.let { "Revisó ${documento.revisadoPor} · ${fecha(it)}" }
                            RegistroSeguimiento(documento.nombre, "Resultado: ${documento.estado}", revision,
                                abrir = { abrirEvento(documento.id, documento.fechaRevision) }) {
                                if (documento.observacionRevision.isNotBlank()) Text(documento.observacionRevision)
                            }
                        }
                    }
                    SeccionSeguimiento.PLAZOS -> {
                        val limite = LocalDate.ofEpochDay(mes).plusMonths(1).toEpochDay()
                        val candidatos = if (!puedeVerPlazos) emptyList()
                            else if (calendario) documentosDelMes(disponibles, mes, limite)
                            else GestionDocumento.documentosEnPlazos(disponibles, hoy)
                        val filtrados = candidatos.filter {
                            val fechaPlazo = LocalDate.ofEpochDay(checkNotNull(it.fechaLimite))
                                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                            filtro.coincideNombre(it.nombre, it.funcionario) && filtro.coincideFecha(fechaPlazo)
                        }
                        item {
                            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                                calendario = !calendario
                                diaElegido = null
                            }) { Text(if (calendario) "Ver próximos 30 días y vencidos" else "Calendario mensual") }
                        }
                        if (calendario) item {
                            CalendarioPlazos(mes, filtrados, diaElegido, hoy,
                                mover = { mes = it; diaElegido = null; volverAlInicioDeLista() },
                                elegir = { diaElegido = if (diaElegido == it) null else it })
                        }
                        val visibles = if (calendario && diaElegido != null)
                            filtrados.filter { it.fechaLimite == diaElegido } else filtrados
                        if (visibles.isEmpty()) item { Text(vacio) }
                        val grupos = visibles.groupBy { documento ->
                            when {
                                calendario -> GestionDocumento.mostrarFecha(checkNotNull(documento.fechaLimite))
                                checkNotNull(documento.fechaLimite) < hoy -> "Vencidos"
                                else -> "Por vencer · Próximos ${GestionDocumento.DIAS_AVISO_PLAZO} días"
                            }
                        }
                        grupos.forEach { (grupo, registros) ->
                            item { Text(grupo, style = MaterialTheme.typography.titleMedium) }
                            items(registros, key = { "plazo_${it.id}" }) { documento ->
                                RegistroSeguimiento(documento.nombre, "${documento.tipo} · ${documento.estado}",
                                    documento.funcionario, abrir = { abrirEvento(documento.id, null, true) }) {
                                    IndicadorPlazo(documento, hoy)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RegistroSeguimiento(
    titulo: String, estado: String, detalleFecha: String?, abrir: (() -> Unit)?,
    detalle: @Composable () -> Unit = {}
) {
    val contenido: @Composable () -> Unit = {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium)
            Text(estado, color = MaterialTheme.colorScheme.primary)
            detalleFecha?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            detalle()
        }
    }
    if (abrir != null) Card(onClick = abrir, modifier = Modifier.fillMaxWidth()) { contenido() }
    else Card(Modifier.fillMaxWidth()) { contenido() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ElegirFechasSeguimiento(
    desde: LocalDate?, hasta: LocalDate?, onCerrar: () -> Unit, onAplicar: (LocalDate, LocalDate) -> Unit
) {
    val estado = rememberDateRangePickerState(
        initialSelectedStartDateMillis = desde?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        initialSelectedEndDateMillis = hasta?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
    )
    BackHandler(onBack = onCerrar)
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = { AdminPanelHeader("Filtrar por fechas", "Elige un día o un rango", onCerrar) },
        bottomBar = {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = onCerrar) { Text("Cancelar") }
                Button(enabled = estado.selectedStartDateMillis != null, onClick = {
                    estado.selectedStartDateMillis?.let { inicio ->
                        onAplicar(diaDeCalendario(inicio), diaDeCalendario(estado.selectedEndDateMillis ?: inicio))
                    }
                }) { Text("Aplicar") }
            }
        }
    ) { padding ->
        DateRangePicker(estado, modifier = Modifier.fillMaxSize().padding(padding), title = null)
    }
}

private fun diaDeCalendario(milis: Long): LocalDate = Instant.ofEpochMilli(milis).atOffset(ZoneOffset.UTC).toLocalDate()

private fun fecha(timestamp: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timestamp))
