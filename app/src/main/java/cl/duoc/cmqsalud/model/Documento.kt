package cl.duoc.cmqsalud.model

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey
import androidx.room.Ignore
import androidx.room.Index

@Entity(tableName = "documentos", indices = [Index(value = ["creadoPorId", "operacionRegistro"], unique = true)])
data class Documento(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val nombre: String,
    @ColumnInfo(defaultValue = "''")
    val descripcion: String = "",
    val tipo: String,
    val funcionario: String,
    val estado: String = "Pendiente",
    val adjuntoUri: String? = null,
    val adjuntoNombre: String? = null,
    val fechaCarga: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0")
    val fechaModificacion: Long = fechaCarga,
    val deletedAt: Long? = null,
    @ColumnInfo(defaultValue = "''")
    val observacionRevision: String = "",
    val revisadoPor: String? = null,
    val fechaRevision: Long? = null,
    val titularId: String? = null,
    val creadoPorId: String? = null,
    @ColumnInfo(defaultValue = "'[]'")
    val adjuntos: List<AdjuntoDocumento> = emptyList(),
    val fechaLimite: Long? = null,
    val contratoId: Int? = null,
    val operacionRegistro: String? = null,
    @ColumnInfo(defaultValue = "0")
    val antecedenteSensible: Boolean = false
) {
    @Ignore var soloEstado: Boolean = false

    fun archivos() = adjuntosCompatibles(adjuntos, adjuntoUri, adjuntoNombre)
    fun gestion() = GestionDocumento(fechaLimite, contratoId)
    fun esSensible() = TipoDocumental.esSensible(tipo, antecedenteSensible)
}
