package cl.duoc.cmqsalud.notificaciones

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import cl.duoc.cmqsalud.data.AuthRepository
import cl.duoc.cmqsalud.data.CMQDatabase
import cl.duoc.cmqsalud.data.ConfiguracionServidor
import cl.duoc.cmqsalud.data.DocumentoEnLineaRepository
import cl.duoc.cmqsalud.data.EquipoRepository
import cl.duoc.cmqsalud.data.avisosDocumentales
import cl.duoc.cmqsalud.data.remote.RetrofitCatalogo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException

class AvisosChatService : Service() {
    private data class Recepcion(val cuenta: String, val servidor: String)

    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tarea: Job? = null
    private var recepcion: Recepcion? = null
    private var ultimoInicio = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ultimoInicio = startId
        val cuenta = intent?.getStringExtra(AvisosAndroid.EXTRA_CUENTA)
        val servidor = ConfiguracionServidor(applicationContext).url.value
        val avisos = AvisosAndroid(this)
        if (cuenta == null || servidor.isBlank() || !avisos.activos(cuenta) || !avisos.permitidos()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val solicitada = Recepcion(cuenta, servidor)
        // Volver a la app no republica el indicador que Android ya permitió descartar.
        if (recepcion == solicitada && tarea?.isActive == true) return START_NOT_STICKY
        recepcion = solicitada
        tarea?.cancel()
        ServiceCompat.startForeground(this, AvisosAndroid.AVISO_SERVICIO, avisos.seguimientoChat(cuenta),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING else 0)
        tarea = ambito.launch {
            try {
                recibirEnSegundoPlano(cuenta, servidor, avisos)
            } finally {
                if (recepcion === solicitada) {
                    recepcion = null
                    stopSelf(ultimoInicio)
                }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun recibirEnSegundoPlano(cuenta: String, servidor: String, avisos: AvisosAndroid) = coroutineScope {
        val auth = AuthRepository(applicationContext)
        val equipo = EquipoRepository(applicationContext, auth, CMQDatabase.getInstance(applicationContext).equipoDao(),
            RetrofitCatalogo.crearEquipo(servidor), servidor)
        val cicloApp = ProcessLifecycleOwner.get().lifecycle
        val seguimiento = launch {
            cicloApp.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) }.distinctUntilChanged()
                .collectLatest { primerPlano ->
                    if (!primerPlano) {
                        val vinculo = equipo.leerVinculo(cuenta) ?: return@collectLatest
                        val fuente = DocumentoEnLineaRepository(applicationContext,
                            RetrofitCatalogo.crearDocumentosEnLinea(servidor)) {
                            equipo.autorizacionDocumental(cuenta, vinculo.id)
                        }
                        coroutineScope {
                            launch { fuente.mantenerMesa() }
                            fuente.avisosDocumentales(vinculo.id).collect { documentos ->
                                if (fuente.mesa.value != null && auth.sesionActual()?.id == cuenta &&
                                    equipo.leerVinculo(cuenta)?.id == vinculo.id) {
                                    avisos.observarDocumentos(cuenta, documentos.map {
                                        it.copy(clave = "${vinculo.id}/${it.clave}")
                                    }, auth.lecturaAvisos())
                                }
                            }
                        }
                    }
                }
        }
        try {
            while (isActive && auth.sesionActual()?.id == cuenta && avisos.activos(cuenta) && avisos.permitidos()) {
                val vinculo = equipo.leerVinculo(cuenta) ?: return@coroutineScope
                if (!cicloApp.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    try {
                        val grupo = equipo.consultar(cuenta, vinculo)
                        if (auth.sesionActual()?.id == cuenta && equipo.leerVinculo(cuenta)?.id == vinculo.id) {
                            avisos.observarChat(cuenta, vinculo.id, grupo.mensajes, viendoChat = false)
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        if (error is HttpException && error.code() == 401) return@coroutineScope
                        // El siguiente intento retoma la consulta cuando vuelve la conexión.
                    }
                }
                delay(5_000L)
            }
        } finally {
            seguimiento.cancel()
        }
    }

    override fun onDestroy() {
        recepcion = null
        ambito.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        fun iniciar(context: Context, cuenta: String) {
            val servicio = Intent(context, AvisosChatService::class.java).putExtra(AvisosAndroid.EXTRA_CUENTA, cuenta)
            // Si la actividad pierde el primer plano en este instante, se reintenta al volver a abrirla.
            runCatching { ContextCompat.startForegroundService(context, servicio) }
        }

        fun detener(context: Context) {
            context.stopService(Intent(context, AvisosChatService::class.java))
        }
    }
}
