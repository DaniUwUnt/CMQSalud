package cl.duoc.cmqsalud.data

import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.GestionDocumento
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.distinctUntilChanged
import cl.duoc.cmqsalud.model.AvisoDocumental
import cl.duoc.cmqsalud.model.MovimientoDocumental
import cl.duoc.cmqsalud.model.ReglasRevision
import kotlinx.coroutines.flow.combine

internal fun FuenteDocumental.avisosDeCambios(usuarioId: String) =
    combine(observarDocumentosPorRevisar(), observarSeguimiento(), observarDecisionesDocumento(), observarMovimientos()) {
            pendientes, correcciones, decisiones, movimientos ->
        buildList<AvisoDocumental> {
            pendientes.filterNot { it.creadoPorId == usuarioId }.forEach { doc ->
                add(AvisoDocumental("pendiente-${doc.id}", doc.fechaCarga, "${doc.tipo} pendiente de revisión", doc.id))
            }
            correcciones.forEach { (doc, cambio) ->
                if (cambio.estado == ReglasRevision.PENDIENTE) {
                    if (cambio.solicitanteId != usuarioId && puedeRevisar(doc)) {
                        add(AvisoDocumental("correccion-${cambio.id}", cambio.fechaSolicitud,
                            "Corrección de ${doc.tipo.lowercase()} pendiente de revisión", doc.id))
                    }
                } else if (cambio.solicitanteId == usuarioId) {
                    cambio.fechaRevision?.let { fecha ->
                        val mensaje = if (cambio.estado == ReglasRevision.APROBADO) "Corrección aprobada"
                            else "Corrección rechazada"
                        add(AvisoDocumental("decision-${doc.id}-$fecha", fecha, mensaje, doc.id))
                    }
                }
            }
            decisiones.forEach { doc ->
                doc.fechaRevision?.let { fecha ->
                    add(AvisoDocumental("decision-${doc.id}-$fecha", fecha, "Documento ${doc.estado.lowercase()}", doc.id))
                }
            }
            movimientos.forEach { movimiento ->
                val clave = if (movimiento.accion in MovimientoDocumental.accionesDeRevision) {
                    "decision-${movimiento.documentoId}-${movimiento.fecha}"
                } else {
                    "movimiento-${movimiento.id}"
                }
                add(AvisoDocumental(clave, movimiento.fecha, movimiento.mensaje,
                    movimiento.documentoId.takeIf { movimiento.disponible }))
            }
        }.distinctBy(AvisoDocumental::clave)
    }

private val diaLocal = flow {
    while (true) {
        emit(LocalDate.now())
        delay(60_000L)
    }
}.distinctUntilChanged()

internal fun avisoPlazo(doc: Documento, hoy: LocalDate, zona: ZoneId = ZoneId.systemDefault()): AvisoDocumental? {
    val limite = doc.fechaLimite ?: return null
    if (doc.deletedAt != null || doc.soloEstado) return null
    val dias = limite - hoy.toEpochDay()
    if (dias !in listOf(GestionDocumento.DIAS_AVISO_PLAZO, 15L, 7L, 1L, 0L, -1L)) return null
    val mensaje = if (dias < 0L) "Venció ayer" else GestionDocumento.estadoPlazo(limite, hoy.toEpochDay())
    val item = if (doc.esSensible()) "Documento restringido" else doc.tipo
    return AvisoDocumental("plazo-${doc.id}-${doc.fechaCarga}-$limite-$dias",
        maxOf(hoy.atStartOfDay(zona).toInstant().toEpochMilli(), doc.fechaCarga), "$item · $mensaje", doc.id)
}

internal fun FuenteDocumental.avisosDocumentales(usuarioId: String) =
    combine(avisosDeCambios(usuarioId), observarTodos(), diaLocal) { cambios, disponibles, hoy ->
        val avisos = cambios + disponibles.mapNotNull { avisoPlazo(it, hoy) }
        if (this is DocumentoEnLineaRepository) avisos.map { it.copy(clave = "$usuarioId/${it.clave}") }
        else avisos
    }
