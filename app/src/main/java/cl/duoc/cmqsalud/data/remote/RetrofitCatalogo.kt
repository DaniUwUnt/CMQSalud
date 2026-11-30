package cl.duoc.cmqsalud.data.remote

import cl.duoc.cmqsalud.data.ConfiguracionServidor
import cl.duoc.cmqsalud.data.PaseSala
import okhttp3.CertificatePinner
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

internal fun solicitudConPase(solicitud: Request, pase: PaseSala): Request {
    val origen = pase.origen.toHttpUrl()
    val destino = solicitud.url
    if (!destino.isHttps || destino.host != origen.host || destino.port != origen.port) {
        throw IOException("La solicitud no corresponde a la dirección de la sala.")
    }
    val autorizada = solicitud.newBuilder().header("X-CMQ-Pase", pase.acceso)
    pase.cloudflare?.let {
        autorizada.header("CF-Access-Client-Id", it.cliente)
            .header("CF-Access-Client-Secret", it.secreto)
    }
    return autorizada.build()
}

object RetrofitCatalogo {
    fun crearServicio(baseUrl: String, configuracion: ConfiguracionServidor? = null): CatalogoApiService {
        return crear(baseUrl, configuracion, seguirRedirecciones = true).create(CatalogoApiService::class.java)
    }

    fun crearEquipo(baseUrl: String, configuracion: ConfiguracionServidor? = null): EquipoApiService {
        return crear(baseUrl, configuracion, seguirRedirecciones = false).create(EquipoApiService::class.java)
    }

    fun crearDocumentosEnLinea(baseUrl: String, configuracion: ConfiguracionServidor? = null): DocumentosEnLineaApi {
        return crear(baseUrl, configuracion, seguirRedirecciones = false, segundos = 40)
            .create(DocumentosEnLineaApi::class.java)
    }

    private fun crear(
        baseUrl: String, configuracion: ConfiguracionServidor?, seguirRedirecciones: Boolean, segundos: Long = 7
    ): Retrofit {
        val requierePase = ConfiguracionServidor.esTunelPinggy(baseUrl) ||
            configuracion?.requierePase(baseUrl) == true
        val cliente = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(if (segundos > 7) 20 else 10, TimeUnit.SECONDS)
            .callTimeout(segundos, TimeUnit.SECONDS)
            .followRedirects(seguirRedirecciones && !requierePase)
        if (requierePase) {
            val base = baseUrl.toHttpUrl()
            val certificado = configuracion?.paseSala(baseUrl)?.certificado
            if (certificado != null) {
                val almacen = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                    load(null, null)
                    setCertificateEntry("sala", certificado)
                }
                val fabrica = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                    init(almacen)
                }
                val confianza = fabrica.trustManagers.filterIsInstance<X509TrustManager>().single()
                val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(confianza), null) }
                cliente.sslSocketFactory(tls.socketFactory, confianza)
                    .certificatePinner(CertificatePinner.Builder()
                        .add(base.host, CertificatePinner.pin(certificado))
                        .build())
            }
            cliente.addInterceptor { cadena ->
                val pase = configuracion?.paseSala(baseUrl)?.takeIf { it.certificado == certificado }
                    ?: throw IOException("Configura el código de invitación de la sala.")
                cadena.proceed(solicitudConPase(cadena.request(), pase))
            }
        } else if (configuracion != null) {
            cliente.addInterceptor { cadena ->
                if (configuracion.requierePase(baseUrl)) throw IOException("Actualiza la conexión a la sala.")
                cadena.proceed(cadena.request())
            }
        }

        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(cliente.build())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }
}
