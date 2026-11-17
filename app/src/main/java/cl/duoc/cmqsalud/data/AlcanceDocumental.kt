package cl.duoc.cmqsalud.data

import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.ReglasRevision

/** Reglas del piloto para los ámbitos descritos en Respuestas MVP. */
object AlcanceDocumental {
    const val PERMISO = "Permiso"
    const val LICENCIA = "Licencia médica"
    const val SENSIBLE = "Antecedente personal sensible"

    val tipos = listOf("Contrato", "Anexo laboral", "Certificado", PERMISO, LICENCIA, SENSIBLE)
    private fun sensible(tipo: String) = tipo == LICENCIA || tipo == SENSIBLE || tipo !in tipos

    enum class Acceso { NINGUNO, ESTADO, COMPLETO }

    private fun mismaUnidad(usuario: UsuarioDemo, titular: UsuarioDemo?) =
        usuario.unidad.isNotBlank() && usuario.unidad.equals(titular?.unidad, ignoreCase = true)

    fun acceso(usuario: UsuarioDemo, documento: Documento, titular: UsuarioDemo?): Acceso = when (usuario.rol) {
        RolDemo.ADMINISTRADOR -> Acceso.NINGUNO
        RolDemo.FUNCIONARIO -> if (documento.titularId == usuario.id) Acceso.COMPLETO else Acceso.NINGUNO
        RolDemo.JEFATURA -> when {
            !mismaUnidad(usuario, titular) -> Acceso.NINGUNO
            documento.tipo == LICENCIA -> Acceso.ESTADO
            sensible(documento.tipo) -> Acceso.NINGUNO
            else -> Acceso.COMPLETO
        }
        RolDemo.ADMINISTRATIVO ->
            if (mismaUnidad(usuario, titular) && (!sensible(documento.tipo) || usuario.accesoSensible))
                Acceso.COMPLETO else Acceso.NINGUNO
        RolDemo.RECURSOS_HUMANOS ->
            if (!sensible(documento.tipo) || usuario.accesoSensible) Acceso.COMPLETO else Acceso.NINGUNO
    }

    fun tiposDeCarga(usuario: UsuarioDemo): List<String> = when (usuario.rol) {
        RolDemo.FUNCIONARIO -> listOf(PERMISO)
        RolDemo.ADMINISTRATIVO, RolDemo.RECURSOS_HUMANOS ->
            tipos.filter { !sensible(it) || usuario.accesoSensible }
        else -> emptyList()
    }

    fun puedeElegirTitular(usuario: UsuarioDemo, titular: UsuarioDemo) = when (usuario.rol) {
        RolDemo.FUNCIONARIO -> usuario.id == titular.id
        RolDemo.ADMINISTRATIVO -> mismaUnidad(usuario, titular)
        RolDemo.RECURSOS_HUMANOS -> true
        else -> false
    }

    fun puedeSolicitar(usuario: UsuarioDemo, documento: Documento, titular: UsuarioDemo?) =
        usuario.rol in setOf(RolDemo.FUNCIONARIO, RolDemo.ADMINISTRATIVO, RolDemo.RECURSOS_HUMANOS) &&
            acceso(usuario, documento, titular) == Acceso.COMPLETO

    fun puedeRevisar(usuario: UsuarioDemo, documento: Documento, titular: UsuarioDemo?) =
        acceso(usuario, documento, titular) == Acceso.COMPLETO &&
            (usuario.rol == RolDemo.RECURSOS_HUMANOS ||
                (usuario.rol == RolDemo.JEFATURA && documento.tipo == PERMISO))

    fun puedeRetirar(usuario: UsuarioDemo, documento: Documento, titular: UsuarioDemo?) =
        usuario.rol == RolDemo.RECURSOS_HUMANOS && documento.estado == ReglasRevision.PENDIENTE &&
            acceso(usuario, documento, titular) == Acceso.COMPLETO
}
