package cl.duoc.cmqsalud.navigation

import cl.duoc.cmqsalud.model.LecturaAvisos
import androidx.compose.runtime.saveable.rememberSaveable
import android.graphics.Bitmap
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import cl.duoc.cmqsalud.data.BorradoresDocumento
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import cl.duoc.cmqsalud.data.RolDemo
import cl.duoc.cmqsalud.data.UsuarioDemo
import cl.duoc.cmqsalud.data.AlcanceDocumental
import cl.duoc.cmqsalud.notificaciones.AperturaAviso
import cl.duoc.cmqsalud.notificaciones.DestinoAviso
import cl.duoc.cmqsalud.ui.screens.RegistroUsuarioScreen
import cl.duoc.cmqsalud.ui.screens.SeguimientoScreen
import cl.duoc.cmqsalud.ui.screens.AdministracionScreen
import cl.duoc.cmqsalud.ui.screens.AuditoriaScreen
import cl.duoc.cmqsalud.ui.screens.DetalleDocumentoScreen
import cl.duoc.cmqsalud.ui.screens.DocumentosScreen
import cl.duoc.cmqsalud.ui.screens.HomeScreen
import cl.duoc.cmqsalud.ui.screens.EquipoScreen
import cl.duoc.cmqsalud.ui.screens.PerfilScreen
import cl.duoc.cmqsalud.ui.screens.RegistroDocumentoScreen
import cl.duoc.cmqsalud.viewmodel.AuthViewModel
import cl.duoc.cmqsalud.viewmodel.CatalogoViewModel
import cl.duoc.cmqsalud.viewmodel.CatalogoViewModelFactory
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModel
import cl.duoc.cmqsalud.viewmodel.EquipoViewModel
import kotlinx.coroutines.flow.MutableStateFlow

object Routes {
    const val HOME = "home"
    const val DOCUMENTOS = "documentos"
    const val REGISTRO = "registro"
    const val DETALLE = "detalle/{id}"
    const val EDITAR = "editar/{id}?reenvio={reenvio}"
    const val ADMINISTRACION = "administracion"
    const val AUDITORIA = "auditoria"
    const val PERFIL = "perfil"
    const val EQUIPO = "equipo"
    const val CREAR_CUENTA = "crear_cuenta"
    const val SEGUIMIENTO = "seguimiento"
    const val PAPELERA = "papelera"

    fun detalle(id: Int) = "detalle/$id"
    fun editar(id: Int, reenvio: Long?) = "editar/$id?reenvio=${reenvio ?: -1L}"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppNavigation(
    navController: NavHostController,
    viewModel: DocumentoViewModel,
    usuario: UsuarioDemo,
    cuentaDocumental: UsuarioDemo?,
    enLinea: Boolean,
    miembroDocumental: String?,
    estadoDocumentos: String?,
    authViewModel: AuthViewModel,
    catalogoFactory: CatalogoViewModelFactory,
    equipoViewModel: EquipoViewModel,
    aperturaAvisos: MutableStateFlow<AperturaAviso?>,
    servidor: String,
    notificacionesActivas: Boolean,
    onConfigurarAvisos: (Boolean) -> Unit,
    onConfigurarServidor: () -> Unit,
    onActivarBiometria: (String) -> Unit,
    onCerrarSesion: () -> Unit
) {
    var confirmarSalida by remember { mutableStateOf(false) }
    val equipoActual by rememberUpdatedState(equipoViewModel)
    val servidorActual by rememberUpdatedState(servidor)
    val avisosActivos by rememberUpdatedState(notificacionesActivas)
    val configurarAvisos by rememberUpdatedState(onConfigurarAvisos)
    val fabricaCatalogo by rememberUpdatedState(catalogoFactory)
    val configurar by rememberUpdatedState(onConfigurarServidor)
    val entrada by navController.currentBackStackEntryAsState()
    val solicitudAviso by aperturaAvisos.collectAsStateWithLifecycle()
    val rutaActual = entrada?.destination?.route
    val rolDocumental = cuentaDocumental?.rol
    val contexto = LocalContext.current.applicationContext
    val borradores = remember(contexto) { BorradoresDocumento(contexto) }
    val claveBorrador = "${usuario.id}/${miembroDocumental ?: "local"}"
    val idDocumental = cuentaDocumental?.id.orEmpty()
    val puedeVerDocumentos = rolDocumental != RolDemo.ADMINISTRADOR
    val cargaPermitida = cuentaDocumental?.let { AlcanceDocumental.tiposDeCarga(it).isNotEmpty() } == true
    var filtroSolicitado by rememberSaveable { mutableStateOf<String?>(null) }
    val estadoMesa by rememberUpdatedState(estadoDocumentos)
    val rutasPrincipales = setOf(Routes.HOME, Routes.DOCUMENTOS, Routes.REGISTRO, Routes.EQUIPO, Routes.PERFIL)
    val redactandoEnEquipo = rutaActual == Routes.EQUIPO && WindowInsets.isImeVisible

    fun irPestana(destino: String) {
        navController.navigate(destino) {
            popUpTo(Routes.HOME) { saveState = true }
            launchSingleTop = true
            restoreState = destino != Routes.REGISTRO
        }
    }

    LaunchedEffect(solicitudAviso, rutaActual, miembroDocumental) {
        val apertura = solicitudAviso ?: return@LaunchedEffect
        if (rutaActual == null) return@LaunchedEffect
        if (apertura.cuenta == usuario.id) {
            when (apertura.destino) {
                DestinoAviso.EQUIPO -> {
                    equipoActual.abrirChat()
                    if (rutaActual != Routes.EQUIPO) irPestana(Routes.EQUIPO)
                }
                DestinoAviso.SEGUIMIENTO -> {
                    if (apertura.miembro == miembroDocumental) apertura.identidad?.let {
                        authViewModel.marcarAvisoVisto(usuario.id, it)
                    }
                    val documento = apertura.documentoId?.takeIf { apertura.miembro == miembroDocumental }
                        ?.let { id -> withTimeoutOrNull(1800) { viewModel.documentoPorId(id).filterNotNull().first() } }
                    val destino = documento?.let { Routes.detalle(it.id) } ?: Routes.SEGUIMIENTO
                    if (rutaActual != destino) navController.navigate(destino) { launchSingleTop = true }
                }
            }
        }
        aperturaAvisos.compareAndSet(apertura, null)
    }

    if (confirmarSalida) {
        AlertDialog(
            onDismissRequest = { confirmarSalida = false },
            title = { Text("¿Cerrar sesión?") },
            text = { Text("Volverás a la pantalla de acceso.") },
            confirmButton = {
                TextButton(onClick = { confirmarSalida = false; onCerrarSesion() }) { Text("Cerrar sesión") }
            },
            dismissButton = {
                TextButton(onClick = { confirmarSalida = false }) { Text("Cancelar") }
            }
        )
    }

    // Las pantallas interiores gestionan sus propias barras del sistema.
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (rutaActual in rutasPrincipales && !redactandoEnEquipo) {
                NavigationBar {
                    val tabs = buildList {
                        add(Triple(Routes.HOME, "Inicio", Icons.Outlined.Home))
                        if (puedeVerDocumentos)
                            add(Triple(Routes.DOCUMENTOS, "Documentos", Icons.Outlined.Description))
                        if (cargaPermitida)
                            add(Triple(Routes.REGISTRO, "Nuevo", Icons.Outlined.AddCircleOutline))
                        add(Triple(Routes.EQUIPO, "Equipo", Icons.Outlined.Groups))
                        add(Triple(Routes.PERFIL, "Mi perfil", Icons.Outlined.PersonOutline))
                    }
                    tabs.forEach { (ruta, etiqueta, icono) ->
                        NavigationBarItem(
                            selected = rutaActual == ruta,
                            onClick = { if (rutaActual != ruta) irPestana(ruta) },
                            icon = { Icon(icono, contentDescription = etiqueta) },
                            label = {
                                Text(etiqueta, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = if (tabs.size == 5) MaterialTheme.typography.labelSmall
                                    else MaterialTheme.typography.labelMedium)
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
        ) {
            composable(Routes.HOME) {
                val sesion by authViewModel.estado.collectAsStateWithLifecycle()
                val foto by produceState<Bitmap?>(null, usuario.id, sesion.versionFoto) {
                    value = authViewModel.fotoActual(usuario.id)
                }
                val leidos by authViewModel.lecturaAvisos.collectAsStateWithLifecycle(initialValue = LecturaAvisos())
                val avisosDocumentales by remember(idDocumental, viewModel) { viewModel.avisosDocumentales(idDocumental) }
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val nuevos = avisosDocumentales.count(leidos::pendiente)
                val grupo by equipoActual.compartido.collectAsStateWithLifecycle()
                val conexion = when {
                    !enLinea && estadoMesa == null -> "Modo local · Solo en este dispositivo"
                    !enLinea -> estadoMesa.orEmpty()
                    grupo.sinConexion -> "Reconectando al equipo…"
                    estadoMesa != null -> estadoMesa.orEmpty()
                    grupo.grupo == null -> "Conectando al equipo…"
                    else -> "Equipo y documentos sincronizados"
                }
                HomeScreen(
                    conexion = conexion,
                    viewModel = viewModel,
                    nombreUsuario = usuario.nombre,
                    fotoPerfil = foto,
                    rol = rolDocumental ?: usuario.rol,
                    onAbrirDocumentos = { estado ->
                        filtroSolicitado = estado
                        irPestana(Routes.DOCUMENTOS)
                    },
                    onAbrirSolicitudes = { navController.navigate(Routes.SEGUIMIENTO) },
                    avisosNuevos = nuevos,
                    onAbrirPapelera = if (rolDocumental == RolDemo.RECURSOS_HUMANOS) {
                        { navController.navigate(Routes.PAPELERA) }
                    } else null,
                    onAbrirAdmin = if (usuario.administraDispositivo) {
                        { navController.navigate(Routes.ADMINISTRACION) }
                    } else null,
                    onAbrirAuditoriaDocumental = if (rolDocumental == RolDemo.ADMINISTRADOR && !usuario.administraDispositivo) {
                        { navController.navigate(Routes.AUDITORIA) }
                    } else null,
                    onVerDetalle = { id -> navController.navigate(Routes.detalle(id)) }
                )
            }
            if (puedeVerDocumentos) composable(Routes.DOCUMENTOS) {
                DocumentosScreen(
                    filtroSolicitado = filtroSolicitado, alAplicar = { filtroSolicitado = null },
                    viewModel = viewModel,
                    enLinea = enLinea,
                    estadoConexion = estadoMesa,
                    onNuevoDocumento = if (cargaPermitida) ({ irPestana(Routes.REGISTRO) }) else null,
                    onVerDetalle = { id -> navController.navigate(Routes.detalle(id)) }
                )
            }
            composable(Routes.PERFIL) {
                PerfilScreen(viewModel = authViewModel,
                    onCerrarSesion = { confirmarSalida = true },
                    onActivarBiometria = onActivarBiometria,
                    notificacionesActivas = avisosActivos,
                    onConfigurarAvisos = configurarAvisos,
                    rolEquipo = rolDocumental.takeIf { enLinea })
            }
            composable(Routes.EQUIPO) {
                EquipoScreen(equipoActual, onConfigurarServidor = configurar)
            }
            composable(Routes.SEGUIMIENTO) {
                SeguimientoScreen(usuario.id, idDocumental, rolDocumental ?: usuario.rol, authViewModel, viewModel,
                    onDocumento = { navController.navigate(Routes.detalle(it)) },
                    onVolver = { navController.popBackStack() })
            }
            if (rolDocumental == RolDemo.RECURSOS_HUMANOS) composable(Routes.PAPELERA) {
                AuditoriaScreen(viewModel, onVolver = { navController.popBackStack() }, mostrarPapelera = true)
            }
            if (cargaPermitida) composable(Routes.REGISTRO) {
                val catalogo: CatalogoViewModel = viewModel(key = "catalogo-$servidorActual", factory = fabricaCatalogo)
                var listo by remember(viewModel, claveBorrador) { mutableStateOf(false) }
                LaunchedEffect(viewModel, claveBorrador) {
                    viewModel.prepararNuevoRegistro(borradores, claveBorrador)
                    listo = true
                }
                if (listo) RegistroDocumentoScreen(
                    viewModel = viewModel,
                    catalogoViewModel = catalogo,
                    onVolver = { irPestana(Routes.DOCUMENTOS) }
                )
            }
            if (usuario.administraDispositivo) {
                composable(Routes.ADMINISTRACION) {
                    AdministracionScreen(
                        viewModel = authViewModel,
                        onVolver = { navController.popBackStack() },
                        onAbrirAuditoria = { navController.navigate(Routes.AUDITORIA) },
                        onCrearCuenta = { authViewModel.limpiarErrores(); navController.navigate(Routes.CREAR_CUENTA) }
                    )
                }
                composable(Routes.CREAR_CUENTA) {
                    RegistroUsuarioScreen(authViewModel, configurar = false, onVolver = { navController.popBackStack() })
                }
            }
            if (usuario.administraDispositivo || rolDocumental == RolDemo.ADMINISTRADOR) composable(Routes.AUDITORIA) {
                AuditoriaScreen(viewModel = viewModel, onVolver = { navController.popBackStack() })
            }
            composable(
                route = Routes.DETALLE,
                arguments = listOf(navArgument("id") { type = NavType.IntType })
            ) { item ->
                val id = item.arguments?.getInt("id") ?: return@composable
                DetalleDocumentoScreen(
                    id = id,
                    viewModel = viewModel,
                    onVolver = { navController.popBackStack() },
                    onEditar = { reenvio -> navController.navigate(Routes.editar(id, reenvio)) },
                    onDocumentoVinculado = { ligado -> navController.navigate(Routes.detalle(ligado)) },
                    usuarioId = idDocumental
                )
            }
            composable(
                route = Routes.EDITAR,
                arguments = listOf(navArgument("id") { type = NavType.IntType },
                    navArgument("reenvio") { type = NavType.LongType; defaultValue = -1L })
            ) { item ->
                val id = item.arguments?.getInt("id") ?: return@composable
                RegistroDocumentoScreen(
                    viewModel = viewModel,
                    documentoId = id,
                    reenvioId = item.arguments?.getLong("reenvio")?.takeIf { it > 0L },
                    onVolver = { navController.popBackStack() }
                )
            }
        }
    }
}
