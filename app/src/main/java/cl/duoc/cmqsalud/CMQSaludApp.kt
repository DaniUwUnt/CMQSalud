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
import androidx.navigation.compose.rememberNavController
import cl.duoc.cmqsalud.data.EquipoRepository
import cl.duoc.cmqsalud.navigation.AppNavigation
import cl.duoc.cmqsalud.navigation.AuthNavigation
import cl.duoc.cmqsalud.viewmodel.AuthViewModel
import cl.duoc.cmqsalud.viewmodel.CatalogoViewModelFactory
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModel
import cl.duoc.cmqsalud.viewmodel.EquipoViewModel
import cl.duoc.cmqsalud.viewmodel.EquipoViewModelFactory

@Composable
fun CMQSaludApp(
    viewModel: DocumentoViewModel,
    authViewModel: AuthViewModel,
    catalogoFactory: CatalogoViewModelFactory,
    equipoRepository: EquipoRepository,
    onBiometria: (String?) -> Unit
) {
    val auth by authViewModel.estado.collectAsStateWithLifecycle()
    val usuario = auth.usuario
    if (usuario == null) {
        AuthNavigation(viewModel = authViewModel, onAccesoRapido = { onBiometria(null) })
    } else key(usuario.id, usuario.rol) {
        val equipo: EquipoViewModel = viewModel(
            key = "equipo-${usuario.id}", factory = EquipoViewModelFactory(equipoRepository, usuario.id)
        )
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle, equipo) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { equipo.mantenerPresencia() }
        }
        val navController = rememberNavController()
        AppNavigation(
            navController = navController,
            viewModel = viewModel,
            usuario = usuario,
            authViewModel = authViewModel,
            catalogoFactory = catalogoFactory,
            equipoViewModel = equipo,
            onActivarBiometria = onBiometria,
            onCerrarSesion = authViewModel::cerrarSesion
        )
    }
}
