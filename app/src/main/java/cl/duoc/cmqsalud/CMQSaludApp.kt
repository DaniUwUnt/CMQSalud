package cl.duoc.cmqsalud

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.navigation.compose.rememberNavController
import cl.duoc.cmqsalud.navigation.AppNavigation
import cl.duoc.cmqsalud.navigation.AuthNavigation
import cl.duoc.cmqsalud.viewmodel.AuthViewModel
import cl.duoc.cmqsalud.viewmodel.CatalogoViewModelFactory
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModel

@Composable
fun CMQSaludApp(
    viewModel: DocumentoViewModel,
    authViewModel: AuthViewModel,
    catalogoFactory: CatalogoViewModelFactory
) {
    val auth by authViewModel.estado.collectAsStateWithLifecycle()
    val usuario = auth.usuario
    if (usuario == null) {
        AuthNavigation(viewModel = authViewModel)
    } else key(usuario.id, usuario.rol) {
        val navController = rememberNavController()
        AppNavigation(
            navController = navController,
            viewModel = viewModel,
            usuario = usuario,
            authViewModel = authViewModel,
            catalogoFactory = catalogoFactory,
            onCerrarSesion = authViewModel::cerrarSesion
        )
    }
}
