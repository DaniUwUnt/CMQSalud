package cl.duoc.cmqsalud.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import cl.duoc.cmqsalud.model.MensajeEquipo
import kotlinx.coroutines.flow.Flow

@Dao
interface EquipoDao {
    @Query("SELECT * FROM mensajes_equipo ORDER BY fecha DESC, id DESC LIMIT 100")
    fun observar(): Flow<List<MensajeEquipo>>

    @Query("SELECT * FROM mensajes_equipo WHERE id = :id AND autorId = :autorId LIMIT 1")
    suspend fun buscar(id: String, autorId: String): MensajeEquipo?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun guardar(mensaje: MensajeEquipo)
}
