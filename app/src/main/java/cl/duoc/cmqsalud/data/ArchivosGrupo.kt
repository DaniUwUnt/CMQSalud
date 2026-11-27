package cl.duoc.cmqsalud.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import cl.duoc.cmqsalud.data.remote.AdjuntoGrupo
import cl.duoc.cmqsalud.data.remote.AdjuntoParaCompartir
import cl.duoc.cmqsalud.model.AdjuntoDocumento
import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.Base64

internal object ArchivosGrupo {
    private const val MAX_ADJUNTOS = 8
    private const val MAX_BYTES = 8 * 1024 * 1024

    fun preparar(contexto: Context, archivos: List<AdjuntoDocumento>): List<AdjuntoParaCompartir> {
        require(archivos.size <= MAX_ADJUNTOS) { "Puedes compartir hasta 8 adjuntos." }
        var disponible = MAX_BYTES
        return archivos.map { archivo ->
            val uri = Uri.parse(archivo.uri)
            if (uri.scheme == "file") {
                val ruta = File(requireNotNull(uri.path)).canonicalFile
                require(ruta.parentFile == contexto.filesDir.canonicalFile && AdjuntoUtils.esAdjuntoInterno(ruta)) {
                    "Hay un adjunto que ya no está disponible."
                }
            } else require(uri.scheme == "content") { "El adjunto no está disponible." }

            val destino = ByteArrayOutputStream()
            val cantidad = requireNotNull(contexto.contentResolver.openInputStream(uri)) {
                "No se pudo leer el adjunto."
            }.use { it.copiarHasta(destino, disponible) }
            require(cantidad > 0) { "Hay un adjunto vacío." }
            disponible -= cantidad
            AdjuntoParaCompartir(archivo.nombre.take(180), Base64.getEncoder().encodeToString(destino.toByteArray()))
        }
    }

    fun guardarTemporal(contexto: Context, adjunto: AdjuntoGrupo, respuesta: ResponseBody): Uri {
        respuesta.use { cuerpo ->
            val extension = when (adjunto.mime) {
                "application/pdf" -> ".pdf"
                "image/jpeg" -> ".jpg"
                "image/png" -> ".png"
                "image/webp" -> ".webp"
                "image/gif" -> ".gif"
                "image/heif" -> ".heif"
                else -> error("El tipo del adjunto no es compatible.")
            }
            require(adjunto.bytes in 1..MAX_BYTES) { "El adjunto supera el tamaño permitido." }
            val carpeta = File(contexto.cacheDir, "adjuntos_grupo").also { it.mkdirs() }
            val archivo = File.createTempFile("cmq_", extension, carpeta)
            try {
                val leidos = archivo.outputStream().use { cuerpo.byteStream().copiarHasta(it, adjunto.bytes) }
                check(leidos == adjunto.bytes) { "La copia del grupo cambió. Vuelve a abrirla." }
                return FileProvider.getUriForFile(contexto, "${contexto.packageName}.fileprovider", archivo)
            } catch (error: Exception) {
                archivo.delete()
                throw error
            }
        }
    }

    private fun InputStream.copiarHasta(destino: OutputStream, limite: Int): Int {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val cantidad = read(buffer)
            if (cantidad < 0) return total
            total += cantidad
            require(total <= limite) { "Los adjuntos superan 8 MB en total o el archivo cambió." }
            destino.write(buffer, 0, cantidad)
        }
    }
}
