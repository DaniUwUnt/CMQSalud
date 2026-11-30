package cl.duoc.cmqsalud.data

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import cl.duoc.cmqsalud.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64

internal fun normalizarUrlServidor(entrada: String, prueba: Boolean): String? {
    if (entrada.isBlank()) return ""
    val url = entrada.trim().toHttpUrlOrNull() ?: return null
    if (url.encodedUsername.isNotEmpty() || url.encodedPassword.isNotEmpty() ||
        url.query != null || url.fragment != null) return null
    val localhost = prueba && url.host in setOf("127.0.0.1", "10.0.2.2") && url.port == 8765
    if (!url.isHttps && !localhost) return null
    return if (url.encodedPath.endsWith("/")) url.toString() else url.newBuilder().addPathSegment("").build().toString()
}

internal class CredencialCloudflare(val cliente: String, val secreto: String)

internal class PaseSala(
    val origen: String,
    val acceso: String,
    val invitacion: String,
    val certificado: X509Certificate? = null,
    val cloudflare: CredencialCloudflare? = null
)

internal fun leerCodigoSala(codigo: String, origen: String? = null): PaseSala? {
    val entrada = codigo.trim()
    val formato = entrada.substringBefore('.')
    if (formato !in setOf("CMQ1", "CMQ2") || entrada.length > 16_384) return null
    val datos = try {
        Base64.getUrlDecoder().decode(entrada.substringAfter('.')).decodeToString().split('\n')
    } catch (_: IllegalArgumentException) {
        return null
    }
    val campos = if (formato == "CMQ1") 4 else 5
    if (datos.size != campos) return null
    val (direccion, invitacion, acceso) = datos
    val base = normalizarUrlServidor(direccion, false) ?: return null
    val url = base.toHttpUrlOrNull() ?: return null
    if (url.port != 443 || url.encodedPath != "/" || (origen != null && origen != base)) return null
    if (!invitacion.matches(Regex("[A-Za-z0-9_-]{1,64}")) ||
        !acceso.matches(Regex("[A-Za-z0-9_-]{43}"))) return null

    val pinggy = ConfiguracionServidor.esTunelPinggy(base)
    if (formato == "CMQ2") {
        if (pinggy || ConfiguracionServidor.esSalaPublicaDePrueba(base) ||
            !url.host.matches(Regex(".+\\.[a-z]{2,63}"))) return null
        val cliente = datos[3]
        val secreto = datos[4]
        if (!cliente.matches(Regex("[A-Za-z0-9_-]{8,120}\\.access")) ||
            !secreto.matches(Regex("[A-Za-z0-9_-]{16,256}"))) return null
        return PaseSala(base, acceso, invitacion, cloudflare = CredencialCloudflare(cliente, secreto))
    }
    if (!pinggy) return null
    val certificado = try {
        val bytes = Base64.getDecoder().decode(datos[3])
        CertificateFactory.getInstance("X.509").generateCertificate(bytes.inputStream()) as? X509Certificate
    } catch (_: IllegalArgumentException) {
        return null
    } catch (_: CertificateException) {
        return null
    } ?: return null
    return PaseSala(base, acceso, invitacion, certificado)
}

data class ServidorSeleccionado(val url: String, val requierePase: Boolean) {
    val ingresoConEquipo get() = requierePase || ConfiguracionServidor.accesoDirecto(url)
}

class ConfiguracionServidor(context: Context) {
    companion object {
        const val USB = "http://127.0.0.1:8765/"
        const val EMULADOR = "http://10.0.2.2:8765/"
        val salaPreparada = normalizarUrlServidor(BuildConfig.SALA_EQUIPO_URL, BuildConfig.DEBUG).orEmpty()

        fun accesoDirecto(url: String) = salaPreparada.isNotBlank() && url == salaPreparada

        internal fun esTunelPinggy(url: String): Boolean {
            val host = url.toHttpUrlOrNull()?.host?.trimEnd('.') ?: return false
            return host.endsWith(".pinggy-free.link") || host.endsWith(".pinggy.link") || host.endsWith(".pinggy.online")
        }

        fun esSalaPublicaDePrueba(url: String): Boolean =
            url.toHttpUrlOrNull()?.host?.trimEnd('.')?.endsWith(".trycloudflare.com") == true
    }

    private val preferencias = context.getSharedPreferences("cmq_servidor_piloto", Context.MODE_PRIVATE)
    private val archivoPase = AtomicFile(File(context.noBackupFilesDir, "pase_sala"))
    private val inicial = BuildConfig.CATALOGO_BASE_URL.ifBlank {
        if (BuildConfig.DEBUG && Build.HARDWARE in setOf("ranchu", "goldfish")) EMULADOR else ""
    }
    private val _seleccion = MutableStateFlow(leerUrl().let { ServidorSeleccionado(it, requierePase(it)) })
    val seleccion = _seleccion.asStateFlow()

    internal fun leerUrl(): String {
        if (salaPreparada.isNotBlank() && preferencias.getString("sala_preparada", null) != salaPreparada) {
            preferencias.edit().putString("sala_preparada", salaPreparada).putString("base", salaPreparada).apply()
            return salaPreparada
        }
        return preferencias.getString("base", null)?.let { normalizarUrlServidor(it, BuildConfig.DEBUG) } ?: inicial
    }

    private fun paseGuardado(origen: String): PaseSala? = runCatching {
        leerCodigoSala(archivoPase.readFully().decodeToString(), origen)
    }.getOrNull()

    internal fun requierePase(origen: String): Boolean =
        esTunelPinggy(origen) || preferencias.getString("base_protegida", null) == origen

    internal fun ingresoConEquipo(origen: String): Boolean = accesoDirecto(origen) || requierePase(origen)

    internal fun paseSala(origen: String): PaseSala? =
        if (requierePase(origen) && preferencias.getString("base", null) == origen) paseGuardado(origen)
        else null

    fun guardar(entrada: String, codigoSala: String = ""): Boolean {
        val pase = if (codigoSala.isNotBlank()) leerCodigoSala(codigoSala) ?: return false else null
        val direccion = normalizarUrlServidor(entrada, BuildConfig.DEBUG) ?: return false
        val elegida = direccion.ifBlank { pase?.origen.orEmpty() }
        if (pase != null && pase.origen != elegida) return false

        val guardado = paseGuardado(elegida)
        val requierePase = pase != null || guardado != null || requierePase(elegida)
        if (requierePase && pase == null && guardado == null) return false
        if (pase != null && runCatching {
                archivoPase.escribir { it.write(codigoSala.trim().encodeToByteArray()) }
            }.isFailure) return false

        preferencias.edit().putString("base", elegida).apply {
            if (requierePase) putString("base_protegida", elegida) else remove("base_protegida")
            apply()
        }
        _seleccion.value = ServidorSeleccionado(elegida, requierePase)
        return true
    }
}
