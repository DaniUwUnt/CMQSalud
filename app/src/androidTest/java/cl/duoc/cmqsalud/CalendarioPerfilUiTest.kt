package cl.duoc.cmqsalud

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cl.duoc.cmqsalud.ui.components.SelectorFechas
import cl.duoc.cmqsalud.ui.screens.AjustesApariencia
import cl.duoc.cmqsalud.ui.theme.Apariencia
import cl.duoc.cmqsalud.ui.theme.PreferenciasVisuales
import cl.duoc.cmqsalud.ui.theme.Tamano
import cl.duoc.cmqsalud.ui.theme.Tema
import java.time.LocalDate
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CalendarioPerfilUiTest {
    @get:Rule val compose = createComposeRule()

    private fun comprobarMes() {
        compose.onNode(SemanticsMatcher("encabezado de diciembre de 2026") { nodo ->
            nodo.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                it.text.startsWith("diciembre", ignoreCase = true) && it.text.contains("2026")
            }
        }).assertIsDisplayed()
    }

    @Test fun registroMuestraMesEnEspanolYConservaElDia() {
        var guardada: LocalDate? = null
        compose.setContent {
            MaterialTheme {
                SelectorFechas("Fecha de vencimiento", LocalDate.of(2026, 12, 25), onCerrar = {}) { fecha, _ ->
                    guardada = fecha
                }
            }
        }
        compose.onNodeWithText("25/12/2026").assertIsDisplayed()
        comprobarMes()
        compose.onNodeWithText("Cancelar").assertIsDisplayed()
        compose.onNodeWithContentDescription("Escribir fecha").performClick()
        val campo = compose.onNode(hasSetTextAction())
        campo.performTextReplacement("31042027")
        compose.onNodeWithText("Aceptar").assertIsNotEnabled()
        campo.performTextReplacement("05/04/2027")
        compose.onNodeWithContentDescription("Ver calendario").performClick()
        compose.onNodeWithText("05/04/2027").assertIsDisplayed()
        compose.onNodeWithText("Aceptar").performClick()
        compose.runOnIdle { assertEquals(LocalDate.of(2027, 4, 5), guardada) }
    }

    @Test fun seguimientoAdmiteUnDiaYValidaElOrdenDelRango() {
        var elegido: Pair<LocalDate, LocalDate>? = null
        compose.setContent {
            MaterialTheme {
                SelectorFechas("Filtrar por fechas", LocalDate.of(2026, 12, 16), rango = true, onCerrar = {}) { inicio, fin ->
                    elegido = inicio to fin
                }
            }
        }
        comprobarMes()
        compose.onNodeWithText("Desde").assertIsDisplayed()
        compose.onNodeWithText("Hasta").assertIsDisplayed()
        compose.onNodeWithText("DD/MM/AAAA").assertIsDisplayed()
        compose.onNodeWithText("Start date").assertDoesNotExist()
        compose.onNodeWithText("Aplicar").performClick()
        val inicio = LocalDate.of(2026, 12, 16)
        compose.runOnIdle { assertEquals(inicio to inicio, elegido) }
        compose.onNodeWithContentDescription("Escribir fecha").performClick()
        val fin = compose.onAllNodes(hasSetTextAction())[1]
        fin.performTextReplacement("15122026")
        compose.onNodeWithText("Aplicar").assertIsNotEnabled()
        fin.performTextReplacement("03012027")
        compose.onNodeWithText("Aplicar").performClick()
        compose.runOnIdle { assertEquals(inicio to LocalDate.of(2027, 1, 3), elegido) }
    }

    @Test fun interruptorGuardaAmbosTemasSinModificarElTamano() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val nombre = "prueba_tema_${UUID.randomUUID()}"
        val aislado = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String?, mode: Int) = baseContext.getSharedPreferences(nombre, mode)
        }
        try {
            val ajustes = Apariencia(aislado)
            ajustes.guardar(Tema.OSCURO, Tamano.GRANDE)
            compose.setContent {
                CompositionLocalProvider(PreferenciasVisuales provides ajustes) {
                    MaterialTheme { AjustesApariencia() }
                }
            }
            compose.onNodeWithText("Tema oscuro").assertIsOn().performClick()
            compose.onNodeWithText("Tema claro").assertIsOff()
            assertEquals(Tema.CLARO, Apariencia(aislado).tema)
            compose.onNodeWithText("Tema claro").performClick()
            compose.onNodeWithText("Tema oscuro").assertIsOn()
            compose.onNodeWithText("Sistema").assertDoesNotExist()
            assertEquals(Tema.OSCURO, Apariencia(aislado).tema)
            assertEquals(Tamano.GRANDE, Apariencia(aislado).tamano)
        } finally {
            base.deleteSharedPreferences(nombre)
        }
    }
}
