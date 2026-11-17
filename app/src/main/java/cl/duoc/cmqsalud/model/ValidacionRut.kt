package cl.duoc.cmqsalud.model

/** Verificación módulo 11 de un RUT chileno de demostración. No confirma identidad. */
object ValidacionRut {
    private val formatoAdmitido = Regex("(?:[0-9]{7,8}-?|[0-9]{1,2}(?:\\.[0-9]{3}){2}-)[0-9Kk]")

    fun normalizado(valor: String): String = valor.uppercase().filter { it.isDigit() || it == 'K' }

    /** Da formato a un RUT completo al abandonar el campo: 123456785 -> 12.345.678-5. */
    fun formateado(valor: String): String {
        val texto = valor.trim()
        if (!formatoAdmitido.matches(texto)) return texto
        val sinFormato = normalizado(texto)
        val cuerpo = sinFormato.dropLast(1)
        val cuerpoConPuntos = cuerpo.reversed().chunked(3).joinToString(".").reversed()
        return "$cuerpoConPuntos-${sinFormato.last()}"
    }

    fun valido(valor: String): Boolean {
        if (!formatoAdmitido.matches(valor.trim())) return false
        val texto = normalizado(valor)
        val cuerpo = texto.dropLast(1)
        var factor = 2
        var suma = 0
        for (digito in cuerpo.reversed()) {
            suma += digito.digitToInt() * factor
            factor = if (factor == 7) 2 else factor + 1
        }
        val calculado = 11 - (suma % 11)
        val dv = when (calculado) {
            11 -> "0"
            10 -> "K"
            else -> calculado.toString()
        }
        return texto.last().toString() == dv
    }
}
