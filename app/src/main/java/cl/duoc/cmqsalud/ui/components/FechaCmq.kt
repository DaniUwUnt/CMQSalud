package cl.duoc.cmqsalud.ui.components

import cl.duoc.cmqsalud.model.GestionDocumento
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

internal object FechaCmq {
    val idioma = Locale.forLanguageTag("es-CL")
    val anios = 1900..2100
    private val entrada = DateTimeFormatter.ofPattern("ddMMuuuu", idioma).withResolverStyle(ResolverStyle.STRICT)
    private val momento = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", idioma)

    fun mostrar(fecha: LocalDate) = GestionDocumento.mostrarFecha(fecha.toEpochDay())
    fun conHora(millis: Long, zona: ZoneId = ZoneId.systemDefault()) = momento.format(Instant.ofEpochMilli(millis).atZone(zona))

    // Material guarda el día de calendario a medianoche UTC. Convertirlo con la zona de Chile restaría un día.
    fun aSelector(fecha: LocalDate?) = fecha?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
    fun deSelector(millis: Long?) = millis?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate() }

    fun paraEscribir(fecha: LocalDate?) = fecha?.format(entrada).orEmpty()
    fun leer(valor: String): LocalDate? {
        if (valor.length != 8) return null
        return runCatching { LocalDate.parse(valor, entrada) }.getOrNull()?.takeIf { it.year in anios }
    }
}
