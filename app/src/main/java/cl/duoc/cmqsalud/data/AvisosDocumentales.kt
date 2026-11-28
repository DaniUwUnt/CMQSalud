package cl.duoc.cmqsalud.data

import cl.duoc.cmqsalud.model.AvisoDocumental
import cl.duoc.cmqsalud.model.MovimientoDocumental
import cl.duoc.cmqsalud.model.ReglasRevision
import kotlinx.coroutines.flow.combine

internal fun FuenteDocumental.avisosDocumentales(usuarioId: String) =
    combine(observarDocumentosPorRevisar(), observarSeguimiento(), observarDecisionesDocumento(), observarMovimientos()) {
            pendientes, correcciones, decisiones, movimientos ->
        buildList<AvisoDocumental> {
            pendientes.filterNot { it.creadoPorId == usuarioId }.forEach { doc ->
                add(AvisoDocumental("pendiente-${doc.id}", doc.fechaCarga, "${doc.tipo} pendiente de revisión"))
            }
            correcciones.forEach { (doc, cambio) ->
                if (cambio.estado == ReglasRevision.PENDIENTE) {
                    if (cambio.solicitanteId != usuarioId && puedeRevisar(doc)) {
                        add(AvisoDocumental("correccion-${cambio.id}", cambio.fechaSolicitud,
                            "Corrección de ${doc.tipo.lowercase()} pendiente de revisión"))
                    }
                } else if (cambio.solicitanteId == usuarioId) {
                    cambio.fechaRevision?.let { fecha ->
                        val mensaje = if (cambio.estado == ReglasRevision.APROBADO) "Corrección aprobada"
                            else "Corrección rechazada"
                        add(AvisoDocumental("decision-${doc.id}-$fecha", fecha, mensaje))
                    }
                }
            }
            decisiones.forEach { doc ->
                doc.fechaRevision?.let { fecha ->
                    add(AvisoDocumental("decision-${doc.id}-$fecha", fecha, "Documento ${doc.estado.lowercase()}"))
                }
            }
            movimientos.forEach { movimiento ->
                val clave = if (movimiento.accion in MovimientoDocumental.accionesDeRevision) {
                    "decision-${movimiento.documentoId}-${movimiento.fecha}"
                } else {
                    "movimiento-${movimiento.id}"
                }
                add(AvisoDocumental(clave, movimiento.fecha, movimiento.mensaje))
            }
        }.distinctBy(AvisoDocumental::clave)
    }
