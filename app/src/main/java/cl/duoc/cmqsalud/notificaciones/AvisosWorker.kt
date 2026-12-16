package cl.duoc.cmqsalud.notificaciones

import cl.duoc.cmqsalud.data.DocumentoRepository
import cl.duoc.cmqsalud.data.VinculosEquipo
import android.content.Context
import android.os.Build
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import cl.duoc.cmqsalud.data.AuthRepository
import cl.duoc.cmqsalud.data.CMQDatabase
import cl.duoc.cmqsalud.data.ConfiguracionServidor
import cl.duoc.cmqsalud.data.DocumentoEnLineaRepository
import cl.duoc.cmqsalud.data.EquipoRepository
import cl.duoc.cmqsalud.data.INTERVALO_CHAT_MS
import cl.duoc.cmqsalud.data.avisosDocumentales
import cl.duoc.cmqsalud.data.remote.RetrofitCatalogo
import cl.duoc.cmqsalud.model.AvisoDocumental
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
        val vinculos = VinculosEquipo(applicationContext)
        if (servidor.isBlank() || vinculos.leer(cuenta, servidor) == null) {
            if (auth.sesionLocal()?.id == cuenta) {
                val local = DocumentoRepository(CMQDatabase.getInstance(applicationContext), auth, applicationContext)
                val eventos = local.avisosDocumentales(cuenta).first()
                if (auth.sesionLocal()?.id == cuenta && configuracion.leerUrl() == servidor &&
                    (servidor.isBlank() || vinculos.leer(cuenta, servidor) == null)) {
                    avisos.observarDocumentos(cuenta, eventos, auth.lecturaAvisos())
                }
            }
            return@coroutineScope Result.success()
        }
        val equipo = EquipoRepository(applicationContext, auth, CMQDatabase.getInstance(applicationContext).equipoDao(),
            RetrofitCatalogo.crearEquipo(servidor, configuracion), servidor, configuracion)
        val vinculo = equipo.leerVinculo(cuenta) ?: return@coroutineScope Result.success()

        fun puedePublicar() = !ciclo.value.isAtLeast(Lifecycle.State.STARTED) && avisos.activos(cuenta) &&
            avisos.permitidos() &&
            configuracion.leerUrl() == servidor && equipo.leerVinculo(cuenta) == vinculo

        suspend fun avisarChat() = consultar {
            val grupo = equipo.consultar(cuenta, vinculo)
            if (puedePublicar()) avisos.observarChat(cuenta, vinculo.id, grupo.mensajes, viendoChat = false)
        }
        val fuente = DocumentoEnLineaRepository(
            applicationContext, RetrofitCatalogo.crearDocumentosEnLinea(servidor, configuracion)
        ) {
            equipo.autorizacionDocumental(cuenta, vinculo.id)
        }
        val novedadesDocumentales = fuente.avisosDocumentales(vinculo.id)
        fun avisarDocumentos(novedades: List<AvisoDocumental>) {
            if (fuente.mesa.value != null && puedePublicar()) {
                avisos.observarDocumentos(cuenta, novedades, auth.lecturaAvisos(), vinculo.id)
            }
        }

        val hasta = inputData.getLong(FIN_DE_ESCUCHA, 0L)
        val ventana = (hasta - System.currentTimeMillis()).coerceIn(0L, VENTANA_AL_SALIR_MS)
        if (ventana > 0) {
            withTimeoutOrNull(ventana) {
                launch {
                    while (puedePublicar()) {
                        avisarChat()
                        delay(INTERVALO_CHAT_MS)
                    }
                }
                launch { fuente.mantenerMesa() }
                novedadesDocumentales.collect(::avisarDocumentos)
            }
            return@coroutineScope Result.success()
        }

        val chat = async { avisarChat() }
        val documentos = async {
            consultar {
                fuente.actualizarMesa()
                avisarDocumentos(novedadesDocumentales.first())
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
        private const val FIN_DE_ESCUCHA = "fin_escucha"
        private const val VENTANA_AL_SALIR_MS = 2 * 60_000L
        private val CON_RED = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun programar(contexto: Context) {
            val solicitud = PeriodicWorkRequestBuilder<AvisosWorker>(15, TimeUnit.MINUTES)
                .setInitialDelay(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(contexto).enqueueUniquePeriodicWork(PERIODICO, ExistingPeriodicWorkPolicy.UPDATE, solicitud)
        }

        fun programarAlSalir(contexto: Context) {
            val solicitud = OneTimeWorkRequestBuilder<AvisosWorker>()
                .setInputData(workDataOf(FIN_DE_ESCUCHA to System.currentTimeMillis() + VENTANA_AL_SALIR_MS))
                .setConstraints(CON_RED)
                .apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    }
                }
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
