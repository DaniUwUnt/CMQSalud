package cl.duoc.cmqsalud.data

import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.MovimientoDocumental
import cl.duoc.cmqsalud.model.TipoDocumental

/** Reglas del piloto para los ámbitos descritos en Respuestas MVP. */
object AlcanceDocumental {
    val PERMISO = TipoDocumental.PERMISO.nombre
    val LICENCIA = TipoDocumental.LICENCIA_MEDICA.nombre
    val tipos = TipoDocumental.registrables.map { it.nombre }

    enum class Acceso { NINGUNO, ESTADO, COMPLETO }

    private fun mismaUnidad(usuario: UsuarioDemo, titular: UsuarioDemo?) =
        usuario.unidad.isNotBlank() && usuario.unidad.equals(titular?.unidad, ignoreCase = true)

    fun acceso(usuario: UsuarioDemo, documento: Documento, titular: UsuarioDemo?) =
        acceso(usuario, documento.tipo, documento.titularId, titular, documento.esSensible())

    private fun acceso(
        usuario: UsuarioDemo, tipo: String, titularId: String?, titular: UsuarioDemo?, sensible: Boolean
    ): Acceso = when (usuario.rol) {
        RolDemo.ADMINISTRADOR -> Acceso.NINGUNO
        RolDemo.FUNCIONARIO -> if (titularId == usuario.id) Acceso.COMPLETO else Acceso.NINGUNO
        RolDemo.JEFATURA -> when {
            !mismaUnidad(usuario, titular) -> Acceso.NINGUNO
            tipo == LICENCIA -> Acceso.ESTADO
            sensible -> Acceso.NINGUNO
            else -> Acceso.COMPLETO
        }
        RolDemo.ADMINISTRATIVO ->
            if (mismaUnidad(usuario, titular) && (!sensible || usuario.accesoSensible))
                Acceso.COMPLETO else Acceso.NINGUNO
        RolDemo.RECURSOS_HUMANOS ->
            if (!sensible || usuario.accesoSensible) Acceso.COMPLETO else Acceso.NINGUNO
    }

    fun recibeMovimiento(
        usuario: UsuarioDemo, accion: String, tipo: String, titularId: String?, autorId: String?, titular: UsuarioDemo?,
        antecedenteSensible: Boolean
    ): Boolean {
        if (acceso(usuario, tipo, titularId, titular, TipoDocumental.esSensible(tipo, antecedenteSensible)) != Acceso.COMPLETO)
            return false
        val papelera = accion in MovimientoDocumental.accionesDePapelera
        val revision = accion in MovimientoDocumental.accionesDeRevision
        return when (usuario.rol) {
            RolDemo.RECURSOS_HUMANOS -> papelera || revision
            RolDemo.JEFATURA -> tipo == PERMISO && (papelera || revision)
            RolDemo.FUNCIONARIO, RolDemo.ADMINISTRATIVO -> papelera && (usuario.id == titularId || usuario.id == autorId)
            RolDemo.ADMINISTRADOR -> false
        }
    }

    fun tiposDeCarga(usuario: UsuarioDemo): List<String> = when (usuario.rol) {
        RolDemo.FUNCIONARIO -> listOf(PERMISO)
        RolDemo.ADMINISTRATIVO, RolDemo.RECURSOS_HUMANOS ->
            tipos.filter { !TipoDocumental.esSensible(it) || usuario.accesoSensible }
        else -> emptyList()
    }

    fun puedeMarcarAntecedente(usuario: UsuarioDemo) = usuario.rol.admiteDatosSensibles() && usuario.accesoSensible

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
        usuario.rol == RolDemo.RECURSOS_HUMANOS && acceso(usuario, documento, titular) == Acceso.COMPLETO
}
