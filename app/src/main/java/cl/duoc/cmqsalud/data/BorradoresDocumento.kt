package cl.duoc.cmqsalud.data

import android.content.Context
import cl.duoc.cmqsalud.model.DocumentoFormErrors
import cl.duoc.cmqsalud.model.DocumentoFormUiState
import com.google.gson.Gson

internal data class BorradorDocumento(val formulario: DocumentoFormUiState, val operacion: String)

internal class BorradoresDocumento(context: Context) {
    private val preferencias = context.applicationContext.getSharedPreferences("cmq_borradores_documentos", Context.MODE_PRIVATE)

    fun leer(clave: String) = decodificar(preferencias.getString(clave, null))

    fun guardar(clave: String, formulario: DocumentoFormUiState, operacion: String, enDisco: Boolean = false): Boolean =
        synchronized(candado) {
            val contenido = formulario.copy(errores = DocumentoFormErrors(), guardando = false,
                guardadoExitoso = false, errorGuardado = null, borradorGuardado = true)
            val editor = preferencias.edit().putString(clave, gson.toJson(BorradorDocumento(contenido, operacion)))
            if (enDisco) editor.commit() else { editor.apply(); true }
        }

    fun quitar(clave: String, operacionEsperada: String? = null) = synchronized(candado) {
        if (operacionEsperada == null || leer(clave)?.operacion == operacionEsperada) {
            preferencias.edit().remove(clave).apply()
        }
    }

    fun urisAdjuntas() = preferencias.all.values.asSequence().mapNotNull { decodificar(it as? String) }
        .flatMap { it.formulario.adjuntos.asSequence() }.map { it.uri }.toSet()

    private fun decodificar(json: String?) = json?.let {
        runCatching { gson.fromJson(it, BorradorDocumento::class.java) }.getOrNull()
    }

    private companion object {
        val candado = Any()
        val gson = Gson()
    }
}
