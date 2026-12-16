package cl.duoc.cmqsalud.data

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.FiltrosDocumentos
import cl.duoc.cmqsalud.model.GestionDocumento
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

internal fun registrosInforme(documentos: List<Documento>) =
    documentos.filter { it.deletedAt == null && !it.soloEstado && !it.esSensible() }

internal fun escribirInforme(documentos: List<Documento>, salida: OutputStream, enLinea: Boolean) {
    val datos = registrosInforme(documentos)
    require(datos.isNotEmpty())
    val totales = FiltrosDocumentos.resumen(datos)
    val hoy = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
    val origen = if (enLinea) "Equipo" else "Dispositivo"
    val paginas = datos.chunked(12)
    val tinta = Paint(Paint.ANTI_ALIAS_FLAG)
    val azul = Color.rgb(18, 60, 83)
    val turquesa = Color.rgb(5, 108, 110)
    val informe = PdfDocument()
    try {
        paginas.forEachIndexed { i, bloque ->
            val hoja = informe.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
            val lienzo = hoja.canvas
            fun texto(valor: String, x: Int, y: Int, ancho: Int, puntos: Int = 10, negrita: Boolean = false, color: Int = azul) {
                tinta.color = color
                tinta.textSize = puntos.toFloat()
                tinta.typeface = if (negrita) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                val limpio = valor.replace(Regex("\\s+"), " ")
                val n = tinta.breakText(limpio, true, ancho.toFloat() - 10, null)
                lienzo.drawText(if (n < limpio.length) limpio.take(n) + "…" else limpio, x.toFloat(), y.toFloat(), tinta)
            }
            texto("CMQ SALUD     /     PILOTO ACADÉMICO", 36, 44, 355, 10, true, turquesa)
            texto("$origen · $hoy", 392, 44, 180)
            texto("Informe documental", 36, 82, 520, 25, true)
            texto("${datos.size} registros     ·     ${totales.pendientes} pendientes     ·     ${totales.aprobados} aprobados     ·     ${totales.rechazados} rechazados",
                36, 109, 523, 11, true, turquesa)
            texto("Documento y titular", 36, 147, 210, 11, true)
            texto("Tipo", 250, 147, 121, 11, true)
            texto("Estado", 371, 147, 100, 11, true)
            texto("Plazo", 466, 147, 99, 11, true)
            bloque.forEachIndexed { indice, d ->
                val y = 176 + indice * 50
                tinta.color = Color.rgb(209, 227, 228)
                lienzo.drawLine(36f, y - 18f, 558f, y - 18f, tinta)
                texto("#${d.id}  ${d.nombre}", 36, y, 212, 10, true)
                texto(d.funcionario, 36, y + 16, 212)
                texto(d.tipo, 250, y, 120)
                texto(d.estado, 371, y, 95, 10, true)
                texto(d.fechaLimite?.let(GestionDocumento::mostrarFecha) ?: "Sin fecha", 466, y, 99)
            }
            texto("Según los filtros aplicados. Se excluyen registros restringidos y adjuntos.", 36, 785, 465, 9)
            texto("Uso académico · Datos de prueba", 36, 803, 335, 10, true, turquesa)
            texto("${i + 1} / ${paginas.size}", 484, 803, 83)
            informe.finishPage(hoja)
        }
        informe.writeTo(salida)
    } finally {
        informe.close()
    }
}
