package cl.duoc.cmqsalud.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.CambioDocumento
import cl.duoc.cmqsalud.model.EventoAuditoriaDocumento
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentoDao {
    @Query("SELECT * FROM documentos WHERE deletedAt IS NULL ORDER BY id DESC")
    fun observarTodos(): Flow<List<Documento>>

    @Query("SELECT * FROM documentos WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observarEliminados(): Flow<List<Documento>>

    @Query("SELECT * FROM documentos WHERE id = :id LIMIT 1")
    fun observarPorId(id: Int): Flow<Documento?>

    @Query("""SELECT * FROM documentos WHERE deletedAt <= :limite AND estado = 'Pendiente'
        AND NOT EXISTS (SELECT 1 FROM cambios_documento c WHERE c.documentoId = documentos.id)""")
    suspend fun buscarExpirados(limite: Long): List<Documento>

    @Query("""DELETE FROM documentos WHERE id = :id AND deletedAt <= :limite AND estado = 'Pendiente'
        AND NOT EXISTS (SELECT 1 FROM cambios_documento c WHERE c.documentoId = documentos.id)""")
    suspend fun purgarPorId(id: Int, limite: Long): Int

    /** Borrado físico bajo autorización del Repository, solo desde papelera. */
    @Query("""DELETE FROM documentos WHERE id = :id AND deletedAt IS NOT NULL AND estado = 'Pendiente'
        AND NOT EXISTS (SELECT 1 FROM cambios_documento c WHERE c.documentoId = documentos.id)""")
    suspend fun eliminarDefinitivamente(id: Int): Int

    @Query("""SELECT adjuntoUri FROM documentos WHERE adjuntoUri IS NOT NULL
        UNION SELECT anterior_adjuntoUri FROM cambios_documento WHERE anterior_adjuntoUri IS NOT NULL
        UNION SELECT propuesta_adjuntoUri FROM cambios_documento WHERE propuesta_adjuntoUri IS NOT NULL""")
    suspend fun urisAdjuntasAnteriores(): List<String>

    @Query("""SELECT adjuntos FROM documentos
        UNION SELECT anterior_adjuntos FROM cambios_documento
        UNION SELECT propuesta_adjuntos FROM cambios_documento""")
    suspend fun listasAdjuntas(): List<String>

    @Query("SELECT * FROM documentos WHERE id = :id LIMIT 1")
    suspend fun buscarPorId(id: Int): Documento?

    @Query("SELECT * FROM documentos WHERE creadoPorId = :autor AND operacionRegistro = :operacion LIMIT 1")
    suspend fun buscarRegistroRepetido(autor: String, operacion: String): Documento?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertar(documento: Documento): Long

    @Update
    suspend fun actualizar(documento: Documento): Int

    @Insert
    suspend fun registrarEvento(evento: EventoAuditoriaDocumento)

    @Query("SELECT * FROM auditoria_documentos WHERE documentoId = :id ORDER BY fecha DESC, id DESC")
    fun observarHistorial(id: Int): Flow<List<EventoAuditoriaDocumento>>

    @Query("SELECT * FROM auditoria_documentos ORDER BY fecha DESC, id DESC")
    fun observarAuditoriaGlobal(): Flow<List<EventoAuditoriaDocumento>>

    @Query("SELECT * FROM auditoria_documentos WHERE accion = 'ELIMINACIÓN' ORDER BY fecha DESC, id DESC")
    fun observarRetiros(): Flow<List<EventoAuditoriaDocumento>>

    @Query("""SELECT * FROM auditoria_documentos WHERE tipoDocumento IS NOT NULL
        AND accion IN (:acciones) ORDER BY fecha DESC, id DESC""")
    fun observarMovimientos(acciones: List<String>): Flow<List<EventoAuditoriaDocumento>>

    @Query("SELECT * FROM cambios_documento ORDER BY fechaSolicitud DESC, id DESC")
    fun observarCambios(): Flow<List<CambioDocumento>>

    @Query("SELECT * FROM cambios_documento WHERE documentoId = :documentoId ORDER BY id DESC")
    fun observarCambiosDocumento(documentoId: Int): Flow<List<CambioDocumento>>

    @Query("SELECT * FROM cambios_documento WHERE documentoId = :documentoId AND estado = 'Pendiente' LIMIT 1")
    suspend fun cambioPendiente(documentoId: Int): CambioDocumento?

    @Query("SELECT * FROM cambios_documento WHERE id = :id LIMIT 1")
    suspend fun buscarCambio(id: Long): CambioDocumento?

    @Query("SELECT COUNT(*) FROM cambios_documento WHERE documentoId = :documentoId")
    suspend fun contarCambios(documentoId: Int): Int

    @Insert
    suspend fun insertarCambio(cambio: CambioDocumento): Long

    @Update
    suspend fun actualizarCambio(cambio: CambioDocumento): Int
}

internal suspend fun DocumentoDao.urisAdjuntasReferenciadas(): Set<String> {
    val conversor = ConversorAdjuntos()
    return buildSet {
        addAll(urisAdjuntasAnteriores())
        listasAdjuntas().forEach { lista -> conversor.desdeJson(lista).forEach { add(it.uri) } }
    }
}
