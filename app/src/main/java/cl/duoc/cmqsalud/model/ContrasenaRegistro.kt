package cl.duoc.cmqsalud.model

object ContrasenaRegistro {
    const val REQUISITOS = "Usa 8 caracteres como mínimo, con una mayúscula, una minúscula y un número."

    fun valida(clave: String): Boolean =
        clave.length >= 8 && clave.any(Char::isUpperCase) &&
            clave.any(Char::isLowerCase) && clave.any(Char::isDigit)
}
