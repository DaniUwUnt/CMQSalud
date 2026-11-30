package cl.duoc.cmqsalud.data

import android.content.Context
import android.os.Build
import cl.duoc.cmqsalud.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal fun normalizarUrlServidor(entrada: String, prueba: Boolean): String? {
    if (entrada.isBlank()) return ""
    val url = entrada.trim().toHttpUrlOrNull() ?: return null
    if (url.encodedUsername.isNotEmpty() || url.encodedPassword.isNotEmpty() ||
        url.query != null || url.fragment != null) return null
    val localhost = prueba && url.host in setOf("127.0.0.1", "10.0.2.2") && url.port == 8765
    if (!url.isHttps && !localhost) return null
    return if (url.encodedPath.endsWith("/")) url.toString() else url.newBuilder().addPathSegment("").build().toString()
}

class ConfiguracionServidor(context: Context) {
    companion object {
        const val USB = "http://127.0.0.1:8765/"
        const val EMULADOR = "http://10.0.2.2:8765/"
        val salaPreparada = normalizarUrlServidor(BuildConfig.SALA_EQUIPO_URL, BuildConfig.DEBUG).orEmpty()

        fun accesoDirecto(url: String) = salaPreparada.isNotBlank() && url == salaPreparada

        fun esSalaPublicaDePrueba(url: String): Boolean =
            url.toHttpUrlOrNull()?.host?.trimEnd('.')?.endsWith(".trycloudflare.com") == true
    }

    private val preferencias = context.getSharedPreferences("cmq_servidor_piloto", Context.MODE_PRIVATE)
    private val inicial = BuildConfig.CATALOGO_BASE_URL.ifBlank {
        if (BuildConfig.DEBUG && Build.HARDWARE in setOf("ranchu", "goldfish")) EMULADOR else ""
    }
    private val _url = MutableStateFlow(leerUrl())
    val url = _url.asStateFlow()

    internal fun leerUrl(): String {
        if (salaPreparada.isNotBlank() && preferencias.getString("sala_preparada", null) != salaPreparada) {
            preferencias.edit().putString("sala_preparada", salaPreparada).putString("base", salaPreparada).apply()
            return salaPreparada
        }
        return preferencias.getString("base", null)?.let { normalizarUrlServidor(it, BuildConfig.DEBUG) } ?: inicial
    }

    fun guardar(entrada: String): Boolean {
        val validada = normalizarUrlServidor(entrada, BuildConfig.DEBUG) ?: return false
        preferencias.edit().putString("base", validada).apply()
        _url.value = validada
        return true
    }
}
