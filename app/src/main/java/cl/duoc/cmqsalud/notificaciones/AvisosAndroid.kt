package cl.duoc.cmqsalud.notificaciones

import cl.duoc.cmqsalud.model.LecturaAvisos
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import cl.duoc.cmqsalud.MainActivity
import cl.duoc.cmqsalud.model.AvisoDocumental
import cl.duoc.cmqsalud.model.MensajeEquipo
import java.text.DateFormat
import java.util.Date

enum class DestinoAviso { EQUIPO, SEGUIMIENTO }

data class AperturaAviso(
    val cuenta: String, val destino: DestinoAviso, val documentoId: Int? = null, val miembro: String? = null,
    val identidad: String? = null
)

internal fun MensajeEquipo.claveChat() = "$autorId/$id"

internal fun AvisoDocumental.claveDeEntrega() = identidad

internal fun mensajesEntrantes(
    mensajes: List<MensajeEquipo>, conocidos: Set<String>?, miembro: String
): List<MensajeEquipo> = if (conocidos == null) emptyList() else mensajes.filter {
    it.autorId != miembro && it.claveChat() !in conocidos
}

class AvisosAndroid(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("notificaciones_cmq", Context.MODE_PRIVATE)
    private val gestor = NotificationManagerCompat.from(app)

    fun permitidos() = gestor.areNotificationsEnabled()
    fun activos(cuenta: String) = prefs.getBoolean("activos_$cuenta", false)
    fun preferenciaGuardada(cuenta: String) = prefs.contains("activos_$cuenta")

    fun configurar(cuenta: String, activos: Boolean) {
        prefs.edit().putBoolean("activos_$cuenta", activos).apply()
        if (!activos) limpiar()
    }

    fun observarChat(cuenta: String, miembro: String, mensajes: List<MensajeEquipo>, viendoChat: Boolean) {
        synchronized(registroChat) {
            val clave = "mensajes_${cuenta}_$miembro"
            val conocidos = prefs.getStringSet(clave, null)
            val entrantes = mensajesEntrantes(mensajes, conocidos, miembro)
            val actuales = mensajes.mapTo(linkedSetOf(), MensajeEquipo::claveChat)
            // Conserva también los ID recientes que aún no figuren en una respuesta repentina más antigua.
            conocidos?.let(actuales::addAll)
            prefs.edit().putStringSet(clave, actuales.take(200).toSet()).apply()

            if (viendoChat) {
                gestor.cancel(AVISO_CHAT)
            } else if (entrantes.isNotEmpty() && activos(cuenta)) {
                publicarMensajes(cuenta, entrantes)
            }
        }
    }

    fun observarDocumentos(cuenta: String, avisos: List<AvisoDocumental>, lectura: LecturaAvisos, miembro: String? = null) {
        synchronized(registroDocumentos) {
            if (!activos(cuenta) || !permitidos()) return
            val recientes = avisos.filter(lectura::pendiente).sortedByDescending { it.fecha }
            val clave = "documentos_$cuenta"
            val entregados = prefs.getStringSet(clave, emptySet()).orEmpty()
            val actuales = recientes.mapTo(linkedSetOf(), AvisoDocumental::claveDeEntrega)
            val resumen = recientes.take(5).joinToString("|") { it.identidad }
            val cambioResumen = prefs.getString("resumen_$cuenta", "") != resumen
            when {
                recientes.isEmpty() -> gestor.cancel(AVISO_DOCUMENTOS)
                actuales.any { it !in entregados } -> publicarDocumentos(cuenta, recientes, miembro)
                // Al leer en la app, actualizar solo si la persona no descartó la notificación.
                cambioResumen && app.getSystemService(NotificationManager::class.java)
                    .activeNotifications.any { it.id == AVISO_DOCUMENTOS } ->
                    publicarDocumentos(cuenta, recientes, miembro, silencioso = true)
            }
            // Mantener todos los pendientes aunque la lista supere 200. Limitar solo los ya retirados.
            val conocidos = actuales + entregados.asSequence().filterNot(actuales::contains).take(200)
            if (cambioResumen || conocidos != entregados) {
                prefs.edit().putStringSet(clave, conocidos).putString("resumen_$cuenta", resumen).apply()
            }
        }
    }

    fun retirarIndicadorAnterior() {
        val notificaciones = app.getSystemService(NotificationManager::class.java)
        if (notificaciones.getNotificationChannel(CANAL_INDICADOR_ANTERIOR) != null) {
            notificaciones.cancel(INDICADOR_ANTERIOR)
            notificaciones.deleteNotificationChannel(CANAL_INDICADOR_ANTERIOR)
        }
    }

    fun limpiar() {
        gestor.cancel(AVISO_CHAT)
        gestor.cancel(AVISO_DOCUMENTOS)
    }

    @SuppressLint("MissingPermission")
    private fun publicarMensajes(cuenta: String, entrantes: List<MensajeEquipo>) {
        if (!permitidos()) return
        canales()
        val reciente = entrantes.first()
        val hora = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(reciente.fecha))
        val estilo = NotificationCompat.MessagingStyle(Person.Builder().setName("Tú").setKey(cuenta).build())
            .setConversationTitle("Chat de CMQ Salud")
            .setGroupConversation(true)
        entrantes.take(8).asReversed().forEach { mensaje ->
            estilo.addMessage(mensaje.texto, mensaje.fecha,
                Person.Builder().setName(mensaje.autor).setKey(mensaje.autorId).build())
        }
        gestor.notify(
            AVISO_CHAT, NotificationCompat.Builder(app, CANAL_CHAT)
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle(reciente.autor)
                .setContentText(reciente.texto)
                .setSubText("Chat de CMQ Salud · $hora")
                .setWhen(reciente.fecha)
                .setShowWhen(true)
                .setStyle(estilo)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(abrir(AVISO_CHAT, cuenta, DestinoAviso.EQUIPO))
                .setAutoCancel(true)
                .build()
        )
    }

    @SuppressLint("MissingPermission")
    private fun publicarDocumentos(cuenta: String, avisos: List<AvisoDocumental>, miembro: String?, silencioso: Boolean = false) {
        if (!permitidos()) return
        canales()
        val estilo = NotificationCompat.InboxStyle()
        avisos.take(5).forEach { estilo.addLine(it.mensaje) }
        val reciente = avisos.first()
        gestor.notify(
            AVISO_DOCUMENTOS, NotificationCompat.Builder(app, CANAL_DOCUMENTOS)
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setOnlyAlertOnce(silencioso)
                .setWhen(reciente.fecha)
                .setContentTitle("Seguimiento documental")
                .setContentText(reciente.mensaje)
                .setStyle(estilo)
                .setContentIntent(abrir(AVISO_DOCUMENTOS, cuenta, DestinoAviso.SEGUIMIENTO, reciente.documentoId, miembro, reciente.identidad))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true)
                .build()
        )
    }

    private fun abrir(
        id: Int, cuenta: String, destino: DestinoAviso, documento: Int? = null, miembro: String? = null, identidad: String? = null
    ): PendingIntent {
        val intencion = Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_CUENTA, cuenta)
            .putExtra(EXTRA_DESTINO, destino.name)
            .putExtra(EXTRA_DOCUMENTO, documento ?: 0)
            .putExtra(EXTRA_MIEMBRO, miembro)
            .putExtra(EXTRA_IDENTIDAD, identidad)
        return PendingIntent.getActivity(app, id, intencion, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun canales() {
        app.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel(CANAL_CHAT, "Mensajes del equipo", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CANAL_DOCUMENTOS, "Avisos documentales", NotificationManager.IMPORTANCE_DEFAULT)
        ))
    }

    companion object {
        private const val INDICADOR_ANTERIOR = 301
        const val EXTRA_CUENTA = "cuenta_aviso"
        const val EXTRA_DESTINO = "destino_aviso"
        const val EXTRA_DOCUMENTO = "documento_aviso"
        const val EXTRA_IDENTIDAD = "identidad_aviso"
        const val EXTRA_MIEMBRO = "miembro_aviso"
        private const val AVISO_CHAT = 302
        private const val AVISO_DOCUMENTOS = 303
        private const val CANAL_INDICADOR_ANTERIOR = "cmq_chat_activo"
        private const val CANAL_CHAT = "cmq_mensajes"
        private const val CANAL_DOCUMENTOS = "cmq_documentos"
        private val registroChat = Any()
        private val registroDocumentos = Any()
    }
}
