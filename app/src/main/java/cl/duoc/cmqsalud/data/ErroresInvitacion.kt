package cl.duoc.cmqsalud.data

import org.json.JSONObject
import retrofit2.HttpException

internal fun mensajeInvitacion(mensaje: String): String? = when (mensaje) {
    "La invitación ya ocupó todos sus cupos." ->
        "Esta invitación ya se usó para otra cuenta. Solicita una con cupo disponible."
    "La invitación venció." -> "La invitación venció. Solicita una nueva."
    "La invitación no corresponde a esta sala." -> "La invitación no corresponde a esta sala. Revisa el código."
    "La invitación es inválida o venció." -> "La invitación no es válida o venció. Solicita una nueva."
    else -> null
}

// Solo traducir respuestas conocidas. Una página de error del túnel no es texto de la aplicación.
internal fun HttpException.errorInvitacion(): String? = runCatching {
    response()?.errorBody()?.charStream()?.use { lector ->
        val buffer = CharArray(2048)
        val cantidad = lector.read(buffer)
        mensajeInvitacion(JSONObject(String(buffer, 0, cantidad)).optString("mensaje"))
    }
}.getOrNull()
