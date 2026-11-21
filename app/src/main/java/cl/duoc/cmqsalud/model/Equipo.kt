package cl.duoc.cmqsalud.model

import androidx.room.Entity
import androidx.room.PrimaryKey

data class MiembroEquipo(
    val id: String,
    val nombre: String,
    val cargo: String,
    val enLinea: Boolean,
    val rol: String? = null,
    val foto: String? = null
)

@Entity(tableName = "mensajes_equipo")
data class MensajeEquipo(
    @PrimaryKey val id: String,
    val autorId: String,
    val autor: String,
    val texto: String,
    val fecha: Long,
    val rolAutor: String? = null
) {
    companion object {
        const val MAX_TEXTO = 500

        fun normalizar(texto: String): String? =
            texto.trim().takeIf { it.isNotEmpty() && it.length <= MAX_TEXTO }
    }
}
