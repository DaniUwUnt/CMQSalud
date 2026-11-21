package cl.duoc.cmqsalud

import cl.duoc.cmqsalud.model.ContrasenaRegistro
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrasenaRegistroTest {
    @Test
    fun admiteOchoCaracteresConLasTresCategorias() {
        assertTrue(ContrasenaRegistro.valida("Clave123"))
    }

    @Test
    fun exigeMayusculaYMinuscula() {
        assertFalse(ContrasenaRegistro.valida("a12345678"))
        assertFalse(ContrasenaRegistro.valida("A12345678"))
    }

    @Test
    fun exigeNumeroYLargoMinimo() {
        assertFalse(ContrasenaRegistro.valida("ClaveSinNumero"))
        assertFalse(ContrasenaRegistro.valida("Ab12345"))
    }
}
