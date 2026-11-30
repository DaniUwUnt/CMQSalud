package cl.duoc.cmqsalud.notificaciones

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cl.duoc.cmqsalud.data.AuthRepository
import cl.duoc.cmqsalud.data.CMQDatabase
import cl.duoc.cmqsalud.data.ConfiguracionServidor
import cl.duoc.cmqsalud.data.DocumentoEnLineaRepository
import cl.duoc.cmqsalud.data.EquipoRepository
import cl.duoc.cmqsalud.data.avisosDocumentales
import cl.duoc.cmqsalud.data.remote.RetrofitCatalogo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import retrofit2.HttpException
import java.io.IOException
import java.util.concurrent.TimeUnit

class AvisosWorker(context: Context, parametros: WorkerParameters) : CoroutineWorker(context, parametros) {
    override suspend fun doWork(): Result = coroutineScope {
        val ciclo = ProcessLifecycleOwner.get().lifecycle.currentStateFlow
        if (ciclo.value.isAtLeast(Lifecycle.State.STARTED)) return@coroutineScope Result.success()
        val auth = AuthRepository(applicationContext)
        val cuenta = auth.sesionActual()?.id ?: return@coroutineScope Result.success()
        val avisos = AvisosAndroid(applicationContext)
        if (!avisos.activos(cuenta) || !avisos.permitidos()) return@coroutineScope Result.success()
        val configuracion = ConfiguracionServidor(applicationContext)
        val servidor = configuracion.seleccion.value.url
        if (servidor.isBlank()) return@coroutineScope Result.success()
        val equipo = EquipoRepository(applicationContext, auth, CMQDatabase.getInstance(applicationContext).equipoDao(),
            RetrofitCatalogo.crearEquipo(servidor, configuracion), servidor, configuracion)
        val vinculo = equipo.leerVinculo(cuenta) ?: return@coroutineScope Result.success()

        fun puedePublicar() = !ciclo.value.isAtLeast(Lifecycle.State.STARTED) &&
            configuracion.leerUrl() == servidor && equipo.leerVinculo(cuenta) == vinculo

        val chat = async {
            consultar {
                val grupo = equipo.consultar(cuenta, vinculo)
                if (puedePublicar()) avisos.observarChat(cuenta, vinculo.id, grupo.mensajes, viendoChat = false)
            }
        }
        val documentos = async {
            consultar {
                val fuente = DocumentoEnLineaRepository(
                    applicationContext, RetrofitCatalogo.crearDocumentosEnLinea(servidor, configuracion)
                ) {
                    equipo.autorizacionDocumental(cuenta, vinculo.id)
                }
                fuente.actualizarMesa()
                if (fuente.mesa.value != null && puedePublicar()) {
                    val novedades = fuente.avisosDocumentales(vinculo.id).first()
                    if (puedePublicar()) avisos.observarDocumentos(cuenta, novedades.map {
                        it.copy(clave = "${vinculo.id}/${it.clave}")
                    }, auth.lecturaAvisos(), vinculo.id)
                }
            }
        }
        val reintentarChat = chat.await()
        val reintentarDocumentos = documentos.await()
        if (puedePublicar() && (reintentarChat || reintentarDocumentos)) Result.retry() else Result.success()
    }

    private suspend fun consultar(accion: suspend () -> Unit): Boolean = try {
        accion()
        false
    } catch (cancelacion: CancellationException) {
        throw cancelacion
    } catch (_: IOException) {
        true
    } catch (error: HttpException) {
        error.code() == 429 || error.code() in 500..599
    } catch (_: IllegalStateException) {
        // La sesión o el vínculo pueden haber cambiado durante la consulta.
        false
    }

    companion object {
        private const val PERIODICO = "avisos_equipo_periodicos"
        private const val AL_SALIR = "avisos_equipo_al_salir"
        private val CON_RED = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun programar(contexto: Context) {
            val solicitud = PeriodicWorkRequestBuilder<AvisosWorker>(15, TimeUnit.MINUTES)
                .setInitialDelay(15, TimeUnit.MINUTES)
                .setConstraints(CON_RED)
                .build()
            WorkManager.getInstance(contexto).enqueueUniquePeriodicWork(PERIODICO, ExistingPeriodicWorkPolicy.KEEP, solicitud)
        }

        fun programarAlSalir(contexto: Context) {
            val solicitud = OneTimeWorkRequestBuilder<AvisosWorker>()
                .setInitialDelay(8, TimeUnit.SECONDS)
                .setConstraints(CON_RED)
                .build()
            WorkManager.getInstance(contexto).enqueueUniqueWork(AL_SALIR, ExistingWorkPolicy.REPLACE, solicitud)
        }

        fun cancelarAlVolver(contexto: Context) {
            WorkManager.getInstance(contexto).cancelUniqueWork(AL_SALIR)
        }

        fun cancelar(contexto: Context) {
            val gestor = WorkManager.getInstance(contexto)
            gestor.cancelUniqueWork(AL_SALIR)
            gestor.cancelUniqueWork(PERIODICO)
        }
    }
}
