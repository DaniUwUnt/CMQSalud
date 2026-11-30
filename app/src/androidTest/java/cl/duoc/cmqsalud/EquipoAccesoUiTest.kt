package cl.duoc.cmqsalud

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cl.duoc.cmqsalud.data.AuthRepository
import cl.duoc.cmqsalud.data.CMQDatabase
import cl.duoc.cmqsalud.data.ConfiguracionServidor
import cl.duoc.cmqsalud.data.DatosRegistroUsuario
import cl.duoc.cmqsalud.data.EquipoRepository
import cl.duoc.cmqsalud.data.RolDemo
import cl.duoc.cmqsalud.data.VinculosEquipo
import cl.duoc.cmqsalud.data.remote.EquipoApiService
import cl.duoc.cmqsalud.data.remote.IngresoEquipo
import cl.duoc.cmqsalud.data.remote.RetrofitCatalogo
import cl.duoc.cmqsalud.data.remote.SesionEquipo
import cl.duoc.cmqsalud.data.remote.VinculoEquipo
import cl.duoc.cmqsalud.ui.components.ConfigurarServidorDialog
import cl.duoc.cmqsalud.ui.screens.EquipoScreen
import cl.duoc.cmqsalud.viewmodel.EquipoViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class EquipoAccesoUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun unCodigoGuardaLaSalaSinEscribirLaUrl() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val preferencias = "sala_privada_test_${UUID.randomUUID()}"
        val carpeta = Files.createTempDirectory(contexto.cacheDir.toPath(), "pase-de-ensayo").toFile()
        val aislado = object : ContextWrapper(contexto) {
            override fun getSharedPreferences(name: String?, mode: Int) =
                baseContext.getSharedPreferences(preferencias, mode)

            override fun getNoBackupFilesDir(): File = carpeta
        }
        val origen = "https://equipo-ensayo.cmq.example/"
        val campos = listOf(origen, "cupo_ensayo", "a".repeat(43), "cliente-de-prueba.access", "secreto-del-dispositivo")
        val codigo = "CMQ2." + Base64.getUrlEncoder().withoutPadding()
            .encodeToString(campos.joinToString("\n").encodeToByteArray())
        try {
            val configuracion = ConfiguracionServidor(aislado)
            assertTrue(configuracion.guardar(""))
            var mostrar by mutableStateOf(true)
            compose.setContent {
                MaterialTheme { if (mostrar) ConfigurarServidorDialog(configuracion) { mostrar = false } }
            }
            compose.onNodeWithText("URL base HTTPS").assertDoesNotExist()
            compose.onNodeWithText("Código de invitación").performTextInput(codigo)
            compose.onNodeWithText("equipo-ensayo.cmq.example").assertIsDisplayed()
            compose.onNodeWithText("Guardar").performClick()
            compose.runOnIdle {
                assertTrue(!mostrar)
                assertEquals(origen, configuracion.seleccion.value.url)
                assertTrue(configuracion.seleccion.value.ingresoConEquipo)
                assertEquals("cupo_ensayo", ConfiguracionServidor(aislado).paseSala(origen)?.invitacion)
            }
        } finally {
            File(carpeta, "pase_sala").delete()
            carpeta.delete()
            contexto.deleteSharedPreferences(preferencias)
        }
    }

    @Test
    fun salaConfiguradaManualmenteConectaConContrasena() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val preferencias = "equipo_acceso_test_${UUID.randomUUID()}"
        val aislado = object : ContextWrapper(contexto) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String?, mode: Int) =
                baseContext.getSharedPreferences(preferencias, mode)
        }
        val db = Room.inMemoryDatabaseBuilder(contexto, CMQDatabase::class.java).build()
        try {
            val auth = AuthRepository(aislado)
            val correo = "soporte@cmq.test"
            val clave = "Ensayo2026"
            val datos = DatosRegistroUsuario("Isabel", "Soto", "Ficticio", "19000001-K", correo,
                "+56980010001", "", "Valparaíso", "Quilpué", RolDemo.ADMINISTRADOR)
            assertNull(auth.registrar(datos, clave, configurar = true))
            val id = requireNotNull(auth.sesionActual()).id
            val url = "https://sala-manual.cmq.test/"
            val vinculo = VinculoEquipo(id, "token-de-prueba")
            val solicitud = AtomicReference<IngresoEquipo>()
            val api = object : EquipoApiService by RetrofitCatalogo.crearEquipo(url) {
                override suspend fun iniciarSesion(ingreso: IngresoEquipo): SesionEquipo {
                    solicitud.set(ingreso)
                    return SesionEquipo(vinculo = vinculo)
                }
            }
            val equipo = EquipoViewModel(EquipoRepository(aislado, auth, db.equipoDao(), api, url), id)
            var mostrar by mutableStateOf(true)
            compose.setContent { MaterialTheme { if (mostrar) EquipoScreen(equipo, onConfigurarServidor = {}) } }
            try {
                compose.onNodeWithText("Conectar mi cuenta").performClick()
                compose.onNodeWithText("Contraseña de tu cuenta").assertIsDisplayed()
                compose.onNodeWithText("Código de invitación").assertDoesNotExist()
                compose.onNodeWithText("Tengo una invitación").performClick()
                compose.onNodeWithText("Código de invitación").assertIsDisplayed()
                compose.onNodeWithText("Entrar con mi contraseña").performClick()
                compose.onNodeWithText("Contraseña de tu cuenta").performTextInput(clave)
                compose.onNodeWithText("Conectar").performClick()
                compose.waitUntil(timeoutMillis = 5_000) { equipo.compartido.value.miembroId == id }
                assertEquals(correo, solicitud.get().correo)
                assertEquals(clave, solicitud.get().clave)
                assertTrue(solicitud.get().conectar)
            } finally {
                compose.runOnIdle { mostrar = false }
                VinculosEquipo(aislado).borrar(id, url, vinculo)
            }
        } finally {
            db.close()
            contexto.deleteSharedPreferences(preferencias)
        }
    }
}
