package cl.duoc.cmqsalud

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.duoc.cmqsalud.data.AuthRepository
import cl.duoc.cmqsalud.data.ConfiguracionServidor
import cl.duoc.cmqsalud.ui.screens.LoginScreen
import cl.duoc.cmqsalud.ui.screens.RegistroUsuarioScreen
import cl.duoc.cmqsalud.ui.theme.CMQSaludTheme
import cl.duoc.cmqsalud.viewmodel.AuthViewModel
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ContrasenaUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val preferencias = "campo_clave_${UUID.randomUUID()}"

    private fun modeloSinCuentas(): AuthViewModel {
        val aislado = object : ContextWrapper(compose.activity.applicationContext) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String?, mode: Int) =
                baseContext.getSharedPreferences(preferencias, mode)
        }
        return AuthViewModel(AuthRepository(aislado), ConfiguracionServidor(aislado))
    }

    @After fun limpiar() {
        compose.activity.deleteSharedPreferences(preferencias)
    }

    private fun SemanticsNodeInteraction.muestra(texto: String) =
        assert(SemanticsMatcher("texto mostrado en el campo") {
            it.config[SemanticsProperties.EditableText].text == texto
        })

    @Test fun ingresoConservaLoEscritoYSeOcultaAlVolver() {
        val modelo = modeloSinCuentas()
        compose.setContent { CMQSaludTheme { LoginScreen(modelo, {}, {}, {}) } }
        val campo = compose.onNodeWithText("Contraseña")
        val mostrar = compose.onNodeWithContentDescription("Mostrar contraseña")
        campo.performScrollTo().performTextInput("Demo-403")
        campo.muestra("•".repeat(8))
        mostrar.assertIsDisplayed().performClick()
        campo.muestra("Demo-403").performTextInput("X")
        compose.onNodeWithContentDescription("Ocultar contraseña").performClick()
        campo.muestra("•".repeat(9))
        mostrar.performClick()
        campo.muestra("Demo-403X")
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        campo.muestra("•".repeat(9))
        mostrar.performClick()
        campo.muestra("Demo-403X")
    }

    @Test fun registroPermiteComprobarCadaCampoPorSeparado() {
        val modelo = modeloSinCuentas()
        compose.setContent { CMQSaludTheme { RegistroUsuarioScreen(modelo, true, {}) } }
        val clave = compose.onNodeWithText("Contraseña *")
        val repetida = compose.onNodeWithText("Confirmar contraseña *")
        clave.performScrollTo().performTextInput("Ensayo-1")
        repetida.performScrollTo().performTextInput("Ensayo-2")
        compose.onNodeWithContentDescription("Mostrar contraseña").performScrollTo().performClick()
        clave.muestra("Ensayo-1")
        repetida.muestra("•".repeat(8))
        compose.onNodeWithContentDescription("Ocultar contraseña").performClick()
        compose.onNodeWithContentDescription("Mostrar confirmación de contraseña").performScrollTo().performClick()
        clave.muestra("•".repeat(8))
        repetida.muestra("Ensayo-2")
    }
}
