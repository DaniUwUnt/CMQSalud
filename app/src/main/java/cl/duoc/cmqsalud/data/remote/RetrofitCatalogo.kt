package cl.duoc.cmqsalud.data.remote

import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitCatalogo {
    fun crearServicio(baseUrl: String): CatalogoApiService {
        return crear(baseUrl, seguirRedirecciones = true).create(CatalogoApiService::class.java)
    }

    fun crearEquipo(baseUrl: String): EquipoApiService {
        return crear(baseUrl, seguirRedirecciones = false).create(EquipoApiService::class.java)
    }

    fun crearDocumentosEnLinea(baseUrl: String): DocumentosEnLineaApi {
        return crear(baseUrl, seguirRedirecciones = false, segundos = 40).create(DocumentosEnLineaApi::class.java)
    }

    private fun crear(baseUrl: String, seguirRedirecciones: Boolean, segundos: Long = 7): Retrofit {
        val cliente = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(if (segundos > 7) 20 else 10, TimeUnit.SECONDS)
            .callTimeout(segundos, TimeUnit.SECONDS)
            .followRedirects(seguirRedirecciones)
            .build()

        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(cliente)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }
}
