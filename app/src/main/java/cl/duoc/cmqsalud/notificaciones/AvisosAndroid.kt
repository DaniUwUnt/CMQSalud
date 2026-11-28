package cl.duoc.cmqsalud.notificaciones

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import cl.duoc.cmqsalud.MainActivity
import cl.duoc.cmqsalud.model.AvisoDocumental
import cl.duoc.cmqsalud.model.MensajeEquipo
import java.text.DateFormat
import java.util.Date

enum class DestinoAviso { EQUIPO, SEGUIMIENTO }

data class AperturaAviso(val cuenta: String, val destino: DestinoAviso)

internal fun MensajeEquipo.claveChat() = "$autorId/$id"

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

    fun observarDocumentos(cuenta: String, avisos: List<AvisoDocumental>, fechaLeida: Long) {
        synchronized(registroDocumentos) {
            if (!activos(cuenta) || !permitidos()) return
            val recientes = avisos.filter { it.fecha > fechaLeida }.sortedByDescending { it.fecha }
            val clave = "documentos_$cuenta"
            val entregados = prefs.getStringSet(clave, emptySet()).orEmpty()
            val nuevos = recientes.filterNot { it.clave in entregados }
            if (nuevos.isNotEmpty()) {
                publicar(AVISO_DOCUMENTOS, CANAL_DOCUMENTOS, cuenta, DestinoAviso.SEGUIMIENTO, "Seguimiento documental",
                    nuevos.map(AvisoDocumental::mensaje))
            } else if (recientes.isEmpty()) {
                gestor.cancel(AVISO_DOCUMENTOS)
            }
            val conocidos = (recientes.map(AvisoDocumental::clave) + entregados).distinct().take(200).toSet()
            prefs.edit().putStringSet(clave, conocidos).apply()
        }
    }

    fun seguimientoChat(cuenta: String): Notification {
        val ajustes = PendingIntent.getActivity(app, AJUSTES_RECEPCION, ajustesIndicador(),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(app, CANAL_SERVICIO)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("Avisos del chat activos")
            .setContentText("CMQ Salud recibe mensajes y avisos de Documentos.")
            .setContentIntent(abrir(AVISO_SERVICIO, cuenta, DestinoAviso.EQUIPO))
            .addAction(0, "Ajustes del indicador", ajustes)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setShowWhen(false)
            .build()
    }

    fun ajustesIndicador(): Intent {
        canales()
        return Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, CANAL_SERVICIO)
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
    private fun publicar(id: Int, canal: String, cuenta: String, destino: DestinoAviso, titulo: String, mensajes: List<String>) {
        if (!permitidos()) return
        canales()
        val estilo = NotificationCompat.InboxStyle()
        mensajes.take(5).forEach { estilo.addLine(it) }
        gestor.notify(
            id, NotificationCompat.Builder(app, canal)
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle(titulo)
                .setContentText(mensajes.first())
                .setStyle(estilo)
                .setContentIntent(abrir(id, cuenta, destino))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true)
                .build()
        )
    }

    private fun abrir(id: Int, cuenta: String, destino: DestinoAviso): PendingIntent {
        val intencion = Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_CUENTA, cuenta)
            .putExtra(EXTRA_DESTINO, destino.name)
        return PendingIntent.getActivity(app, id, intencion, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun canales() {
        app.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel(CANAL_CHAT, "Mensajes del equipo", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CANAL_DOCUMENTOS, "Avisos documentales", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CANAL_SERVICIO, "Indicador de recepción en segundo plano", NotificationManager.IMPORTANCE_LOW)
        ))
    }

    companion object {
        const val AVISO_SERVICIO = 301
        const val EXTRA_CUENTA = "cuenta_aviso"
        const val EXTRA_DESTINO = "destino_aviso"
        private const val AVISO_CHAT = 302
        private const val AVISO_DOCUMENTOS = 303
        private const val AJUSTES_RECEPCION = 304
        private const val CANAL_SERVICIO = "cmq_chat_activo"
        private const val CANAL_CHAT = "cmq_mensajes"
        private const val CANAL_DOCUMENTOS = "cmq_documentos"
        private val registroChat = Any()
        private val registroDocumentos = Any()
    }
}
