package cl.duoc.cmqsalud

import android.content.Intent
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
import cl.duoc.cmqsalud.data.ConfiguracionServidor
import cl.duoc.cmqsalud.data.DocumentoRepository
import cl.duoc.cmqsalud.data.LimpiezaPapelera
import cl.duoc.cmqsalud.notificaciones.AperturaAviso
import cl.duoc.cmqsalud.notificaciones.AvisosAndroid
import cl.duoc.cmqsalud.notificaciones.DestinoAviso
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import cl.duoc.cmqsalud.ui.theme.CMQSaludTheme
import cl.duoc.cmqsalud.viewmodel.AuthViewModel
import cl.duoc.cmqsalud.viewmodel.AuthViewModelFactory
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModel
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModelFactory

class MainActivity : FragmentActivity() {
    private val aperturaAvisos = MutableStateFlow<AperturaAviso?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        recibirAviso(intent)
        AvisosAndroid(applicationContext).retirarIndicadorAnterior()

        val database = CMQDatabase.getInstance(applicationContext)
        LimpiezaPapelera.programar(applicationContext)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { LimpiezaPapelera.ejecutar(applicationContext) }
        }
        val servidor = ConfiguracionServidor(applicationContext)
        val authFactory = AuthViewModelFactory(AuthRepository(applicationContext), servidor)
        val authViewModel = ViewModelProvider(this, authFactory)[AuthViewModel::class.java]
        val docRepository = DocumentoRepository(database, authViewModel.repository, applicationContext)
        val docFactory = DocumentoViewModelFactory(docRepository)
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
                CMQSaludApp(documentoViewModel, authViewModel, authViewModel.configuracion,
                    database.equipoDao(), aperturaAvisos) { clave ->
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recibirAviso(intent)
    }

    private fun recibirAviso(intent: Intent) {
        val cuenta = intent.getStringExtra(AvisosAndroid.EXTRA_CUENTA) ?: return
        val destino = DestinoAviso.entries.firstOrNull { it.name == intent.getStringExtra(AvisosAndroid.EXTRA_DESTINO) }
            ?: return
        val documento = intent.getIntExtra(AvisosAndroid.EXTRA_DOCUMENTO, 0).takeIf { it > 0 }
        val miembro = intent.getStringExtra(AvisosAndroid.EXTRA_MIEMBRO)
        aperturaAvisos.value = AperturaAviso(cuenta, destino, documento, miembro,
            intent.getStringExtra(AvisosAndroid.EXTRA_IDENTIDAD))
        intent.removeExtra(AvisosAndroid.EXTRA_IDENTIDAD)
        intent.removeExtra(AvisosAndroid.EXTRA_CUENTA)
        intent.removeExtra(AvisosAndroid.EXTRA_DESTINO)
        intent.removeExtra(AvisosAndroid.EXTRA_DOCUMENTO)
        intent.removeExtra(AvisosAndroid.EXTRA_MIEMBRO)
    }
}
