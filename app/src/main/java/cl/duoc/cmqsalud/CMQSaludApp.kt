package cl.duoc.cmqsalud

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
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
import cl.duoc.cmqsalud.data.remote.RetrofitCatalogo
import cl.duoc.cmqsalud.navigation.AppNavigation
import cl.duoc.cmqsalud.navigation.AuthNavigation
import cl.duoc.cmqsalud.ui.components.ConfigurarServidorDialog
import cl.duoc.cmqsalud.viewmodel.AuthViewModel
import cl.duoc.cmqsalud.viewmodel.CatalogoViewModelFactory
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModel
import cl.duoc.cmqsalud.viewmodel.EquipoViewModel
import cl.duoc.cmqsalud.viewmodel.EquipoViewModelFactory

@Composable
fun CMQSaludApp(
    viewModel: DocumentoViewModel,
    authViewModel: AuthViewModel,
    configuracion: ConfiguracionServidor,
    equipoDao: EquipoDao,
    onBiometria: (String?) -> Unit
) {
    val auth by authViewModel.estado.collectAsStateWithLifecycle()
    val usuario = auth.usuario
    if (usuario == null) {
        AuthNavigation(viewModel = authViewModel, onAccesoRapido = { onBiometria(null) })
    } else key(usuario.id, usuario.rol) {
        val servidor by configuracion.url.collectAsStateWithLifecycle()
        val contexto = LocalContext.current.applicationContext
        val servicios = remember(servidor) {
            val url = servidor.takeIf(String::isNotBlank)
            val catalogo = CatalogoViewModelFactory(CatalogoRepository(url?.let(RetrofitCatalogo::crearServicio)))
            val equipo = EquipoRepository(contexto, authViewModel.repository, equipoDao,
                url?.let(RetrofitCatalogo::crearEquipo), servidor)
            catalogo to equipo
        }
        val equipo: EquipoViewModel = viewModel(
            key = "equipo-${usuario.id}-$servidor", factory = EquipoViewModelFactory(servicios.second, usuario.id)
        )
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle, equipo) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { equipo.mantenerPresencia() }
        }
        val navController = rememberNavController()
        var mostrarServidor by rememberSaveable { mutableStateOf(false) }
        AppNavigation(
            navController = navController,
            viewModel = viewModel,
            usuario = usuario,
            authViewModel = authViewModel,
            catalogoFactory = servicios.first,
            equipoViewModel = equipo,
            servidor = servidor,
            onConfigurarServidor = { mostrarServidor = true },
            onActivarBiometria = onBiometria,
            onCerrarSesion = authViewModel::cerrarSesion
        )
        if (mostrarServidor) ConfigurarServidorDialog(configuracion) { mostrarServidor = false }
    }
}
