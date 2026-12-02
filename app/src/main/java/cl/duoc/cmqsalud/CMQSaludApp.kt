package cl.duoc.cmqsalud

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.rememberNavController
import cl.duoc.cmqsalud.data.EquipoRepository
import cl.duoc.cmqsalud.data.EquipoDao
import cl.duoc.cmqsalud.data.CatalogoRepository
import cl.duoc.cmqsalud.data.ConfiguracionServidor
import cl.duoc.cmqsalud.data.DocumentoEnLineaRepository
import cl.duoc.cmqsalud.data.UsuarioDemo
import cl.duoc.cmqsalud.data.remote.RetrofitCatalogo
import cl.duoc.cmqsalud.navigation.AppNavigation
import cl.duoc.cmqsalud.navigation.AuthNavigation
import cl.duoc.cmqsalud.notificaciones.AperturaAviso
import cl.duoc.cmqsalud.notificaciones.AvisosAndroid
import cl.duoc.cmqsalud.notificaciones.AvisosWorker
import cl.duoc.cmqsalud.notificaciones.PermisoInicialAvisos
import cl.duoc.cmqsalud.ui.components.ConfigurarServidorDialog
import cl.duoc.cmqsalud.viewmodel.AuthViewModel
import cl.duoc.cmqsalud.viewmodel.CatalogoViewModelFactory
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModel
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModelFactory
import cl.duoc.cmqsalud.viewmodel.EquipoViewModel
import cl.duoc.cmqsalud.viewmodel.EquipoViewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

private data class ContextoDocumental(
    val modelo: DocumentoViewModel,
    val cuenta: UsuarioDemo?,
    val estado: String?
)

@Composable
private fun recordarDocumentos(
    contexto: Context,
    usuario: UsuarioDemo,
    servidor: String,
    requierePase: Boolean,
    configuracion: ConfiguracionServidor,
    miembro: String?,
    equipo: EquipoRepository,
    local: DocumentoViewModel
): ContextoDocumental = key(servidor, miembro, requierePase) {
    if (miembro == null || servidor.isBlank()) {
        if (usuario.origenEquipo == null) ContextoDocumental(local, usuario, null)
        else ContextoDocumental(local, null, "Conecta tu cuenta de Equipo para ver los documentos.")
    } else {
        val fabrica = remember(equipo) {
            DocumentoViewModelFactory(DocumentoEnLineaRepository(
                contexto, RetrofitCatalogo.crearDocumentosEnLinea(servidor, configuracion)
            ) { equipo.autorizacionDocumental(usuario.id, miembro) })
        }
        val modelo: DocumentoViewModel = viewModel(
            key = "documentos-${usuario.id}-$servidor-$miembro-$requierePase", factory = fabrica
        )
        val fuente = checkNotNull(modelo.fuenteEnLinea)
        val mesa by fuente.mesa.collectAsStateWithLifecycle()
        val error by fuente.errorConexion.collectAsStateWithLifecycle()
        val ciclo = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(ciclo, fuente) {
            ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) { fuente.mantenerMesa() }
        }
        ContextoDocumental(modelo, mesa?.cuenta, error ?: if (mesa == null) "Conectando con Documentos…" else null)
    }
}

@Composable
fun CMQSaludApp(
    viewModel: DocumentoViewModel,
    authViewModel: AuthViewModel,
    configuracion: ConfiguracionServidor,
    equipoDao: EquipoDao,
    aperturaAvisos: MutableStateFlow<AperturaAviso?>,
    onBiometria: (String?) -> Unit
) {
    val auth by authViewModel.estado.collectAsStateWithLifecycle()
    val usuario = auth.usuario
    val contexto = LocalContext.current.applicationContext
    val avisos = remember(contexto) { AvisosAndroid(contexto) }
    var mostrarServidor by rememberSaveable { mutableStateOf(false) }
    if (usuario == null) {
        LaunchedEffect(contexto) {
            AvisosWorker.cancelar(contexto)
            avisos.limpiar()
        }
        AuthNavigation(viewModel = authViewModel, onAccesoRapido = { onBiometria(null) },
            onConfigurarServidor = { mostrarServidor = true })
    } else key(usuario.id, usuario.rol) {
        val seleccion by configuracion.seleccion.collectAsStateWithLifecycle()
        val servidor = seleccion.url
        val servicios = remember(seleccion) {
            val url = servidor.takeIf(String::isNotBlank)
            val catalogo = CatalogoViewModelFactory(CatalogoRepository(
                url?.let { RetrofitCatalogo.crearServicio(it, configuracion) }
            ))
            val equipo = EquipoRepository(contexto, authViewModel.repository, equipoDao,
                url?.let { RetrofitCatalogo.crearEquipo(it, configuracion) }, servidor, configuracion)
            catalogo to equipo
        }
        val equipo: EquipoViewModel = viewModel(
            key = "equipo-${usuario.id}-$servidor-${seleccion.requierePase}",
            factory = EquipoViewModelFactory(servicios.second, usuario.id)
        )
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val cicloAplicacion = ProcessLifecycleOwner.get().lifecycle
        LaunchedEffect(lifecycle, equipo) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { equipo.mantenerPresencia() }
        }
        val remoto by equipo.compartido.collectAsStateWithLifecycle()
        val miembro = remoto.miembroId
        val documentos = recordarDocumentos(
            contexto, usuario, servidor, seleccion.requierePase, configuracion, miembro, servicios.second, viewModel
        )
        val modeloDocumental = documentos.modelo
        val fuente = modeloDocumental.fuenteEnLinea
        val cuentaDocumental = documentos.cuenta
        val idDocumental = cuentaDocumental?.id
        var notificacionesActivas by remember(usuario.id) { mutableStateOf(avisos.activos(usuario.id)) }
        val configurarAvisos: (Boolean) -> Unit = { activo ->
            avisos.configurar(usuario.id, activo)
            notificacionesActivas = activo
        }

        LaunchedEffect(lifecycle, equipo, usuario.id, notificacionesActivas, modeloDocumental, idDocumental) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                fun sigueEnSesion() = authViewModel.repository.sesionActual()?.id == usuario.id &&
                    configuracion.leerUrl() == servidor
                launch {
                    combine(equipo.compartido, equipo.chatVisible) { estado, visible -> estado to visible }
                        .collect { (estado, visible) ->
                            val miembro = estado.miembroId ?: return@collect
                            val grupo = estado.grupo ?: return@collect
                            if (sigueEnSesion() && servicios.second.leerVinculo(usuario.id)?.id == miembro) {
                                avisos.observarChat(usuario.id, miembro, grupo.mensajes, viendoChat = visible)
                            }
                        }
                }
                if (notificacionesActivas && idDocumental != null) launch {
                    combine(modeloDocumental.avisosDocumentales(idDocumental), authViewModel.lecturaAvisos) { documentos, vistos ->
                        documentos to vistos
                    }.collect { (documentos, vistos) ->
                        if (sigueEnSesion() &&
                            (fuente == null || servicios.second.leerVinculo(usuario.id)?.id == miembro)) {
                            val conOrigen = if (fuente == null) documentos else documentos.map {
                                it.copy(clave = "$miembro/${it.clave}")
                            }
                            avisos.observarDocumentos(usuario.id, conOrigen, vistos, miembro.takeIf { fuente != null })
                        }
                    }
                }
            }
        }
        DisposableEffect(cicloAplicacion, contexto, servidor, usuario.id, miembro, notificacionesActivas) {
            if (miembro != null && notificacionesActivas) {
                AvisosWorker.programar(contexto)
                val observador = LifecycleEventObserver { _, evento ->
                    when (evento) {
                        Lifecycle.Event.ON_START -> AvisosWorker.cancelarAlVolver(contexto)
                        Lifecycle.Event.ON_STOP -> if (avisos.permitidos()) AvisosWorker.programarAlSalir(contexto)
                        else -> Unit
                    }
                }
                cicloAplicacion.addObserver(observador)
                onDispose { cicloAplicacion.removeObserver(observador) }
            } else {
                AvisosWorker.cancelar(contexto)
                onDispose { }
            }
        }
        key(servidor, miembro, cuentaDocumental?.rol) {
            AppNavigation(
                navController = rememberNavController(),
                viewModel = modeloDocumental,
                usuario = usuario,
                cuentaDocumental = cuentaDocumental,
                enLinea = fuente != null,
                miembroDocumental = miembro.takeIf { fuente != null },
                estadoDocumentos = documentos.estado,
                authViewModel = authViewModel,
                catalogoFactory = servicios.first,
                equipoViewModel = equipo,
                aperturaAvisos = aperturaAvisos,
                servidor = servidor,
                notificacionesActivas = notificacionesActivas,
                onConfigurarAvisos = configurarAvisos,
                onConfigurarServidor = { mostrarServidor = true },
                onActivarBiometria = onBiometria,
                onCerrarSesion = authViewModel::cerrarSesion
            )
        }
        PermisoInicialAvisos(usuario.id, avisos, configurarAvisos)
    }
    if (mostrarServidor) ConfigurarServidorDialog(configuracion) {
        mostrarServidor = false
        authViewModel.comprobarServidorDeSesion()
    }
}
