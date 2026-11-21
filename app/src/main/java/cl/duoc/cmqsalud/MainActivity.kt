package cl.duoc.cmqsalud

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import cl.duoc.cmqsalud.data.AuthRepository
import cl.duoc.cmqsalud.data.CMQDatabase
import cl.duoc.cmqsalud.data.CatalogoRepository
import cl.duoc.cmqsalud.data.DocumentoRepository
import cl.duoc.cmqsalud.data.EquipoRepository
import cl.duoc.cmqsalud.data.LimpiezaPapelera
import cl.duoc.cmqsalud.data.remote.RetrofitCatalogo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import cl.duoc.cmqsalud.ui.theme.CMQSaludTheme
import cl.duoc.cmqsalud.viewmodel.AuthViewModel
import cl.duoc.cmqsalud.viewmodel.AuthViewModelFactory
import cl.duoc.cmqsalud.viewmodel.CatalogoViewModelFactory
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModel
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModelFactory

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val database = CMQDatabase.getInstance(applicationContext)
        LimpiezaPapelera.programar(applicationContext)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { LimpiezaPapelera.ejecutar(applicationContext) }
        }
        val authRepository = AuthRepository(applicationContext)
        val docRepository = DocumentoRepository(database, authRepository, applicationContext)
        val docFactory = DocumentoViewModelFactory(docRepository)
        val authFactory = AuthViewModelFactory(authRepository)
        val servidor = BuildConfig.CATALOGO_BASE_URL.takeIf(String::isNotBlank)
        val apiCatalogo = servidor?.let(RetrofitCatalogo::crearServicio)
        val catalogoFactory = CatalogoViewModelFactory(CatalogoRepository(apiCatalogo))
        val equipo = EquipoRepository(applicationContext, authRepository, database.equipoDao(),
            servidor?.let(RetrofitCatalogo::crearEquipo), servidor.orEmpty())

        val authViewModel = ViewModelProvider(this, authFactory)[AuthViewModel::class.java]
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(resultado: BiometricPrompt.AuthenticationResult) {
                    authViewModel.finalizarBiometria(resultado.cryptoObject?.cipher)
                }

                override fun onAuthenticationError(codigo: Int, mensaje: CharSequence) {
                    val voluntario = codigo in setOf(
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED
                    )
                    authViewModel.cancelarBiometria(
                        mensaje = if (voluntario) null else mensaje.toString(),
                        usarContrasena = codigo == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    )
                }
            }
        )

        setContent {
            CMQSaludTheme {
                val documentoViewModel: DocumentoViewModel = viewModel(factory = docFactory)
                CMQSaludApp(documentoViewModel, authViewModel, catalogoFactory, equipo) { clave ->
                    authViewModel.prepararBiometria(clave) { cipher, alta ->
                        val info = BiometricPrompt.PromptInfo.Builder()
                            .setTitle(if (alta) "Activar acceso biométrico" else "Ingresar a CMQ Salud")
                            .setSubtitle("Usa la biometría configurada en este dispositivo.")
                            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                            .setNegativeButtonText(if (alta) "Cancelar" else "Usar contraseña")
                            .build()
                        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
                    }
                }
            }
        }
    }
}
