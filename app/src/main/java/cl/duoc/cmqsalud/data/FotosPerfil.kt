package cl.duoc.cmqsalud.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

internal class FotosPerfil(private val context: Context) {
    private val resolutor = context.contentResolver

    fun foto(id: String): Bitmap? = runCatching {
        archivo(id).openRead().use { BitmapFactory.decodeStream(it) }
    }.getOrNull()

    fun miniatura(id: String): String? {
        val original = foto(id) ?: return null
        val (ancho, alto) = ajustar(original.width, original.height, limite = 112)
        val pequena = Bitmap.createScaledBitmap(original, ancho, alto, true)
        return try {
            val bytes = ByteArrayOutputStream()
            if (pequena.compress(Bitmap.CompressFormat.JPEG, 72, bytes)) {
                Base64.getEncoder().encodeToString(bytes.toByteArray()).takeIf { it.length <= 16_384 }
            } else null
        } finally {
            if (pequena !== original) pequena.recycle()
            original.recycle()
        }
    }

    fun guardar(id: String, uri: Uri) {
        val foto = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolutor, uri)) { decoder, info, _ ->
                val (ancho, alto) = ajustar(info.size.width, info.size.height)
                decoder.setTargetSize(ancho, alto)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val opciones = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolutor.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opciones) }
            val (ancho, alto) = ajustar(opciones.outWidth, opciones.outHeight)
            opciones.inSampleSize = max(1, max(opciones.outWidth / ancho, opciones.outHeight / alto))
            opciones.inJustDecodeBounds = false
            val original = requireNotNull(resolutor.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opciones)
            })
            Bitmap.createScaledBitmap(original, ancho, alto, true).also {
                if (it !== original) original.recycle()
            }
        }
        try {
            archivo(id).escribir { check(foto.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
        } finally {
            foto.recycle()
        }
    }

    fun quitar(id: String) = archivo(id).delete()

    private fun archivo(id: String): AtomicFile = AtomicFile(
        File(File(context.noBackupFilesDir, "fotos_perfil"), "${UUID.fromString(id)}.jpg")
    )

    private fun ajustar(ancho: Int, alto: Int, limite: Int = 512): Pair<Int, Int> {
        require(ancho > 0 && alto > 0)
        val factor = minOf(limite.toDouble() / max(ancho, alto), 1.0)
        return max(1, (ancho * factor).roundToInt()) to max(1, (alto * factor).roundToInt())
    }
}
