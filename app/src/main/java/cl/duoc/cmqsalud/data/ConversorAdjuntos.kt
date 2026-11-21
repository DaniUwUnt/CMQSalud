package cl.duoc.cmqsalud.data

import androidx.room.TypeConverter
import cl.duoc.cmqsalud.model.AdjuntoDocumento
import org.json.JSONArray
import org.json.JSONObject

class ConversorAdjuntos {
    @TypeConverter
    fun desdeJson(valor: String): List<AdjuntoDocumento> {
        val elementos = JSONArray(valor)
        return List(elementos.length()) { posicion ->
            val entrada = elementos.getJSONObject(posicion)
            AdjuntoDocumento(entrada.getString("uri"), entrada.getString("nombre"))
        }
    }

    @TypeConverter
    fun aJson(adjuntos: List<AdjuntoDocumento>): String {
        val elementos = JSONArray()
        adjuntos.forEach { elementos.put(JSONObject().put("uri", it.uri).put("nombre", it.nombre)) }
        return elementos.toString()
    }
}
