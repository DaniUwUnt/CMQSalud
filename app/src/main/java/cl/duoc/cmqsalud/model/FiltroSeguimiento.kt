package cl.duoc.cmqsalud.model

import java.text.Normalizer
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

internal class FiltroSeguimiento(
    busqueda: String,
    desde: LocalDate?,
    hasta: LocalDate?,
    zona: ZoneId = ZoneId.systemDefault()
) {
    private val consulta = normalizar(busqueda.trim())
    private val inicio = desde?.atStartOfDay(zona)?.toInstant()?.toEpochMilli()
    private val finExclusivo = hasta?.plusDays(1)?.atStartOfDay(zona)?.toInstant()?.toEpochMilli()

    fun coincideNombre(vararg nombres: String) =
        consulta.isEmpty() || nombres.any { normalizar(it).contains(consulta) }

    fun coincideFecha(fecha: Long) =
        (inicio == null || fecha >= inicio) && (finExclusivo == null || fecha < finExclusivo)

    private fun normalizar(texto: String) =
        Normalizer.normalize(texto.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(DIACRITICOS, "")

    private companion object {
        val DIACRITICOS = Regex("\\p{M}+")
    }
}
