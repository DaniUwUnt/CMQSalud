package cl.duoc.cmqsalud.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cl.duoc.cmqsalud.model.EventoAuditoriaDocumento
import cl.duoc.cmqsalud.model.AdjuntoDocumento
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Elimina físicamente documentos tras 20 días. La auditoría de purga se conserva. */
object LimpiezaPapelera {
    suspend fun ejecutar(context: Context): Int {
        val db = CMQDatabase.getInstance(context)
        val dao = db.documentoDao()
        val limite = System.currentTimeMillis() - PapeleraRetencion.MILISEGUNDOS
        val archivosCandidatos = db.withTransaction {
            val vencidos = dao.buscarExpirados(limite)
            val adjuntos = mutableListOf<String>()
            vencidos.forEach { doc ->
                if (dao.purgarPorId(doc.id, limite) > 0) {
                    doc.archivos().mapTo(adjuntos, AdjuntoDocumento::uri)
                    dao.registrarEvento(
                        EventoAuditoriaDocumento(
                            documentoId = doc.id,
                            documentoNombre = doc.nombre,
                            actorCorreo = "sistema@local",
                            actorNombre = "Sistema",
                            accion = "PURGA AUTOMÁTICA",
                            descripcion = "Eliminación definitiva tras 20 días en papelera",
                            tipoDocumento = doc.tipo, titularId = doc.titularId, creadoPorId = doc.creadoPorId,
                            antecedenteSensible = doc.antecedenteSensible
                        )
                    )
                }
            }
            Pair(vencidos.size, adjuntos.distinct())
        }
        // La purga conserva los archivos referenciados por documentos y versiones.
        db.withTransaction {
            val referenciados = dao.urisAdjuntasReferenciadas() + BorradoresDocumento(context).urisAdjuntas()
            withContext(Dispatchers.IO) {
                archivosCandidatos.second.filterNot { it in referenciados }.forEach {
                    AdjuntoUtils.borrarFotoInterna(context, it)
                }
                val limiteHuerfanos = System.currentTimeMillis() -
                    (PapeleraRetencion.MILISEGUNDOS + TimeUnit.DAYS.toMillis(1))
                context.filesDir.listFiles()?.forEach { archivo ->
                    val uri = Uri.fromFile(archivo).toString()
                    if (AdjuntoUtils.esAdjuntoInterno(archivo) &&
                        archivo.lastModified() < limiteHuerfanos && uri !in referenciados
                    ) AdjuntoUtils.borrarFotoInterna(context, uri)
                }
            }
        }
        return archivosCandidatos.first
    }

    fun programar(context: Context) {
        // WorkManager es aproximado: no ejecuta exactamente a la hora 20 días.
        val solicitud = PeriodicWorkRequestBuilder<LimpiezaPapeleraWorker>(1, TimeUnit.DAYS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "limpieza_papelera_20_dias", ExistingPeriodicWorkPolicy.KEEP, solicitud
        )
    }
}

class LimpiezaPapeleraWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        LimpiezaPapelera.ejecutar(applicationContext)
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}
