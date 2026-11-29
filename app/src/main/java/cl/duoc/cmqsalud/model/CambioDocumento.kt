package cl.duoc.cmqsalud.model

import androidx.room.Embedded
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

data class ContenidoDocumento(
    val nombre: String,
    val descripcion: String,
    val adjuntoUri: String? = null,
    val adjuntoNombre: String? = null,
    @ColumnInfo(defaultValue = "'[]'")
    val adjuntos: List<AdjuntoDocumento> = emptyList(),
    val fechaLimite: Long? = null,
    val contratoId: Int? = null
) {
    fun archivos() = adjuntosCompatibles(adjuntos, adjuntoUri, adjuntoNombre)
}

fun Documento.contenido() = ContenidoDocumento(nombre, descripcion, adjuntos = archivos(),
    fechaLimite = fechaLimite, contratoId = contratoId)

@Entity(tableName = "cambios_documento", indices = [Index("documentoId")])
data class CambioDocumento(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentoId: Int,
    val titularPropuestoId: String?,
    val titularPropuestoNombre: String,
    val solicitanteId: String,
    val solicitanteNombre: String,
    val solicitanteCorreo: String,
    val fechaSolicitud: Long,
    @Embedded(prefix = "anterior_") val anterior: ContenidoDocumento,
    @Embedded(prefix = "propuesta_") val propuesta: ContenidoDocumento,
    val campos: String,
    val estado: String = ReglasRevision.PENDIENTE,
    val revisorNombre: String? = null,
    val revisorCorreo: String? = null,
    val fechaRevision: Long? = null,
    val motivo: String = "",
    val reenvioDe: Long? = null
)

data class SeguimientoDocumento(val documento: Documento, val cambio: CambioDocumento)
