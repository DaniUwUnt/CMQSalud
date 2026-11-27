package cl.duoc.cmqsalud.model

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey

data class MiembroEquipo(
    val id: String,
    val nombre: String,
    val cargo: String,
    val enLinea: Boolean,
    val rol: String? = null,
    val foto: String? = null,
    val escribiendo: Boolean = false
)

data class ReferenciaMensaje(val id: String, val autorId: String)

data class RespuestaEquipo(val id: String, val autorId: String, val autor: String, val texto: String) {
    fun referencia() = ReferenciaMensaje(id, autorId)
}

@Entity(tableName = "mensajes_equipo")
data class MensajeEquipo(
    @PrimaryKey val id: String,
    val autorId: String,
    val autor: String,
    val texto: String,
    val fecha: Long,
    val rolAutor: String? = null,
    @Embedded(prefix = "respuesta_") val respuesta: RespuestaEquipo? = null
) {
    fun citar() = RespuestaEquipo(id, autorId, autor, texto)

    companion object {
        const val MAX_TEXTO = 500

        fun normalizar(texto: String): String? =
            texto.trim().takeIf { it.isNotEmpty() && it.length <= MAX_TEXTO }
    }
}
