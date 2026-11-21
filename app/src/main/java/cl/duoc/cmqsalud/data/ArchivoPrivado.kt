package cl.duoc.cmqsalud.data

import android.util.AtomicFile
import java.io.FileOutputStream

internal inline fun AtomicFile.escribir(guardar: (FileOutputStream) -> Unit) {
    val salida = startWrite()
    try {
        guardar(salida)
        finishWrite(salida)
    } catch (error: Exception) {
        failWrite(salida)
        throw error
    }
}
