package cl.duoc.cmqsalud.data

import android.net.Uri
import cl.duoc.cmqsalud.model.AdjuntoDocumento
import cl.duoc.cmqsalud.model.CambioDocumento
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.EventoAuditoriaDocumento
import cl.duoc.cmqsalud.model.MovimientoDocumental
import cl.duoc.cmqsalud.model.SeguimientoDocumento
import kotlinx.coroutines.flow.Flow

interface FuenteDocumental {
    fun observarTodos(): Flow<List<Documento>>
    fun observarPorId(id: Int): Flow<Documento?>
    fun observarHistorial(id: Int): Flow<List<EventoAuditoriaDocumento>>
    fun observarCambios(id: Int): Flow<List<CambioDocumento>>
    fun observarSeguimiento(): Flow<List<SeguimientoDocumento>>
    fun observarDocumentosPorRevisar(): Flow<List<Documento>>
    fun observarDecisionesDocumento(): Flow<List<Documento>>
    fun observarMovimientos(): Flow<List<MovimientoDocumental>>
    fun observarPapelera(): Flow<List<DocumentoEnPapelera>>
    fun observarAuditoriaGlobal(): Flow<List<EventoAuditoriaDocumento>>
    fun titularesDeCarga(): List<UsuarioDemo>
    fun tiposDeCarga(): List<String>
    fun puedeSolicitar(documento: Documento): Boolean
    fun puedeRevisar(documento: Documento): Boolean
    fun puedeRetirar(documento: Documento): Boolean
    suspend fun guardar(documento: Documento, operacion: String? = null): Long
    suspend fun actualizar(documento: Documento, reenvioDe: Long? = null): Boolean
    suspend fun revisar(id: Int, cambioId: Long?, nuevoEstado: String, observacion: String): Boolean
    suspend fun rectificarDecision(id: Int, estadoVisto: String, fechaModificacionVista: Long, observacion: String): Boolean
    suspend fun eliminar(documento: Documento, motivo: String = "")
    suspend fun restaurar(id: Int): Boolean
    suspend fun borrarDefinitivamente(id: Int): Boolean
    suspend fun abrirAdjunto(archivo: AdjuntoDocumento): Uri = Uri.parse(archivo.uri)
}
