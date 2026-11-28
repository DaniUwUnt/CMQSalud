package cl.duoc.cmqsalud.data

import android.content.Context
import android.util.AtomicFile
import cl.duoc.cmqsalud.data.remote.VinculoEquipo
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID

internal class VinculosEquipo(context: Context) {
    private val carpeta = File(context.noBackupFilesDir, "grupo_compartido")

    fun leer(id: String, servidor: String): VinculoEquipo? = runCatching {
        val datos = leerArchivo(archivo(id, servidor), servidor)
            ?: leerArchivo(anterior(id), servidor)
            ?: return null
        VinculoEquipo(datos.getString("id"), datos.getString("token"))
    }.getOrNull()

    fun guardar(id: String, servidor: String, vinculo: VinculoEquipo) {
        val datos = JSONObject().put("origen", servidor).put("id", vinculo.id).put("token", vinculo.token)
        archivo(id, servidor).escribir { it.write(datos.toString().encodeToByteArray()) }
    }

    fun borrar(id: String, servidor: String, vinculo: VinculoEquipo) {
        if (leer(id, servidor) != vinculo) return
        archivo(id, servidor).delete()
        val viejo = anterior(id)
        if (leerArchivo(viejo, servidor) != null) viejo.delete()
    }

    private fun leerArchivo(archivo: AtomicFile, servidor: String) = runCatching {
        JSONObject(archivo.readFully().decodeToString()).takeIf { it.getString("origen") == servidor }
    }.getOrNull()

    private fun archivo(id: String, servidor: String): AtomicFile {
        val huella = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(servidor.encodeToByteArray()))
        return AtomicFile(File(carpeta, "${UUID.fromString(id)}-$huella.json"))
    }

    private fun anterior(id: String) = AtomicFile(File(carpeta, "${UUID.fromString(id)}.json"))
}
