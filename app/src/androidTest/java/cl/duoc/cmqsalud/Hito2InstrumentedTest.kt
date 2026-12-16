package cl.duoc.cmqsalud

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cl.duoc.cmqsalud.data.AlcanceDocumental
import cl.duoc.cmqsalud.data.AuthRepository
import cl.duoc.cmqsalud.data.BorradoresDocumento
import cl.duoc.cmqsalud.data.CMQDatabase
import cl.duoc.cmqsalud.data.ContratoDemo
import cl.duoc.cmqsalud.data.DatosOficialesCuenta
import cl.duoc.cmqsalud.data.DatosRegistroUsuario
import cl.duoc.cmqsalud.data.DocumentoRepository
import cl.duoc.cmqsalud.data.EquipoRepository
import cl.duoc.cmqsalud.data.PapeleraRetencion
import cl.duoc.cmqsalud.data.remote.EnvioEquipo
import cl.duoc.cmqsalud.data.RolDemo
import cl.duoc.cmqsalud.data.urisAdjuntasReferenciadas
import cl.duoc.cmqsalud.model.AdjuntoDocumento
import cl.duoc.cmqsalud.model.ContrasenaRegistro
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.DocumentoFormUiState
import cl.duoc.cmqsalud.model.ReglasRevision
import cl.duoc.cmqsalud.model.contenido
import cl.duoc.cmqsalud.viewmodel.DocumentoViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class Hito2InstrumentedTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun crearCuentaDebilEsRechazadoPorRepositorio() = enMemoria { auth, _, _ ->
        crearCuentas(auth)
        val incompleta = datos(8, "Alta de prueba", "alta@cmq.test", RolDemo.FUNCIONARIO, "Salud Norte")
        assertEquals(ContrasenaRegistro.REQUISITOS, auth.registrar(incompleta, "a12345678"))
        assertFalse(auth.listarCuentas(SOPORTE).any { it.correo == incompleta.correo })
        assertNull(auth.registrar(incompleta, CLAVE))
    }

    @Test
    fun marcaSensibleConservaElTipoYRestringeLaVistaLocal() = enMemoria { auth, db, archivos ->
        crearCuentas(auth)
        ingresar(auth, RRHH)
        val repo = DocumentoRepository(db, auth, archivos)
        val titular = auth.titularesDisponibles().single { it.correo == MARTA }
        val registro = documento("Certificado con acceso restringido", "Certificado", titular.id)
            .copy(antecedenteSensible = true)
        val id = repo.guardar(registro).toInt()
        val guardado = requireNotNull(repo.observarPorId(id).first())
        assertEquals("Certificado", guardado.tipo)
        assertTrue(guardado.antecedenteSensible)
        assertTrue(repo.revisar(id, null, ReglasRevision.APROBADO, ""))

        ingresar(auth, GESTION)
        assertNull(repo.observarPorId(id).first())
        assertTrue(repo.observarMovimientos().first().isEmpty())
        val denegado = runCatching { repo.guardar(registro) }
        assertTrue(denegado.exceptionOrNull() is IllegalArgumentException)

        ingresar(auth, MARTA)
        assertEquals(id, repo.observarPorId(id).first()?.id)
    }

    @Test
    fun adjuntosSeConservanEnVigenciaHistorialYPapelera() = enMemoria { auth, db, archivos ->
        crearCuentas(auth)
        ingresar(auth, RRHH)
        val repo = DocumentoRepository(db, auth, archivos)
        val dao = db.documentoDao()
        val titular = auth.titularesDisponibles().single { it.correo == MARTA }
        val foto = File.createTempFile("adjunto_ev3_", ".jpg", archivos.filesDir)
        val pdf = File.createTempFile("adjunto_ev3_", ".pdf", archivos.filesDir)
        val nuevaFoto = File.createTempFile("adjunto_ev3_", ".jpg", archivos.filesDir)
        val archivoSoloPapelera = File.createTempFile("adjunto_ev3_", ".pdf", archivos.filesDir)
        val temporales = listOf(foto, pdf, nuevaFoto, archivoSoloPapelera)
        fun adjunto(archivo: File, nombre: String) = AdjuntoDocumento(Uri.fromFile(archivo).toString(), nombre)
        try {
            val iniciales = listOf(adjunto(foto, "Fotografía.jpg"), adjunto(pdf, "Evidencia.pdf"))
            val fragil = documento("Contrato de ensayo", "Contrato", titular.id).copy(adjuntos = iniciales)
            val id = repo.guardar(fragil).toInt()
            assertEquals(iniciales, dao.buscarPorId(id)?.archivos())
            assertTrue(repo.revisar(id, null, ReglasRevision.APROBADO, ""))
            ingresar(auth, MARTA)
            val vigente = requireNotNull(repo.observarPorId(id).first())
            val propuestos = listOf(iniciales.last(), adjunto(nuevaFoto, "Fotografía nueva.jpg"))
            assertTrue(repo.actualizar(vigente.copy(adjuntos = propuestos)))
            val cambio = requireNotNull(dao.cambioPendiente(id))
            assertEquals(iniciales, dao.buscarPorId(id)?.archivos())
            assertEquals(iniciales, cambio.anterior.archivos())
            assertEquals(propuestos, cambio.propuesta.archivos())
            ingresar(auth, RRHH)
            assertTrue(repo.revisar(id, cambio.id, ReglasRevision.APROBADO, ""))
            assertEquals(propuestos, dao.buscarPorId(id)?.archivos())
            val conArchivoCompartido = fragil.copy(nombre = "Otro contrato", adjuntos =
                listOf(iniciales.first(), adjunto(archivoSoloPapelera, "Anexo.pdf")))
            val otroId = repo.guardar(conArchivoCompartido).toInt()
            repo.eliminar(requireNotNull(dao.buscarPorId(otroId)))
            assertTrue(repo.borrarDefinitivamente(otroId))
            assertTrue(foto.exists())
            assertFalse(archivoSoloPapelera.exists())
            assertTrue(iniciales.all { it.uri in dao.urisAdjuntasReferenciadas() })
        } finally {
            temporales.forEach(File::delete)
        }
    }

    @Test
    fun equipoLocalDistingueSesionDeCuentaHabilitadaYConservaMensajes() = enMemoria { auth, db, archivos ->
        crearCuentas(auth)
        val repo = EquipoRepository(archivos, auth, db.equipoDao(), api = null, baseUrl = "")
        assertNull(auth.cambiarPermisos(SOPORTE, MARTA, RolDemo.FUNCIONARIO, "Salud Norte",
            ContratoDemo.INDEFINIDO, false, cargo = "Gestora documental"))
        ingresar(auth, MARTA)
        val marta = requireNotNull(auth.sesionActual())
        val integrantes = repo.grupoLocal(marta.id).first().miembros
        assertEquals(marta.id, integrantes.single { it.enLinea }.id)
        assertTrue(integrantes.any { it.nombre.contains("Diego") && !it.enLinea })
        assertEquals("Gestora documental", auth.perfilActual()?.cargo)
        val mensaje = EnvioEquipo(UUID.randomUUID().toString(), "  Mensaje de ensayo  ")
        repo.enviarLocal(marta.id, mensaje)
        repo.enviarLocal(marta.id, mensaje)
        ingresar(auth, DIEGO)
        val otro = requireNotNull(auth.sesionActual())
        val recibido = repo.grupoLocal(otro.id).first().mensajes.single()
        assertEquals(marta.id, recibido.autorId)
        assertEquals(RolDemo.FUNCIONARIO.name, recibido.rolAutor)
        assertEquals("Mensaje de ensayo", recibido.texto)
        assertTrue(repo.grupoLocal(marta.id).first().mensajes.isEmpty())
        assertTrue(runCatching { repo.enviarLocal(marta.id, mensaje) }.isFailure)
        ingresar(auth, SOPORTE)
        assertNull(auth.cambiarEstado(SOPORTE, MARTA, false))
        val admin = requireNotNull(auth.sesionActual())
        assertFalse(repo.grupoLocal(admin.id).first().miembros.any { it.id == marta.id })
    }

    @Test
    fun fotoEsPrivadaDeLaCuentaYSePuedeQuitar() = enMemoria { auth, db, archivos ->
        crearCuentas(auth)
        val equipo = EquipoRepository(archivos, auth, db.equipoDao(), api = null, baseUrl = "")
        ingresar(auth, MARTA)
        val marta = requireNotNull(auth.sesionActual())
        val imagen = File.createTempFile("foto_perfil_", ".png", archivos.cacheDir)
        val bitmap = Bitmap.createBitmap(1024, 640, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.BLUE)
            imagen.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertNull(auth.actualizarFoto(marta.id, Uri.fromFile(imagen)))
            assertEquals(512, auth.fotoActual(marta.id)?.width)
            ingresar(auth, DIEGO)
            val diego = requireNotNull(auth.sesionActual())
            assertNull(auth.fotoActual(marta.id))
            assertNotNull(equipo.grupoLocal(diego.id).first().miembros.single { it.id == marta.id }.foto)
            assertNotNull(auth.actualizarFoto(marta.id, null))
            ingresar(auth, MARTA)
            assertNotNull(auth.fotoActual(marta.id))
            assertNull(auth.actualizarFoto(marta.id, null))
            assertNull(auth.fotoActual(marta.id))
            assertNull(equipo.grupoLocal(marta.id).first().miembros.single { it.id == marta.id }.foto)
        } finally {
            bitmap.recycle()
            imagen.delete()
            ingresar(auth, MARTA)
            auth.actualizarFoto(marta.id, null)
        }
    }

    @Test
    fun cuentasYPertenenciaRestringenDocumentos() = enMemoria { auth, db, archivos ->
        crearCuentas(auth)
        val repo = DocumentoRepository(db, auth, archivos)
        ingresar(auth, RRHH)
        val titular = auth.titularesDisponibles().single { it.correo == MARTA }
        val contrato = repo.guardar(documento("Contrato laboral", "Contrato", titular.id)).toInt()
        val licencia = repo.guardar(documento("Diagnóstico reservado de prueba", AlcanceDocumental.LICENCIA, titular.id)
            .copy(descripcion = "Contenido ficticio reservado")).toInt()
        assertTrue(repo.revisar(contrato, null, ReglasRevision.APROBADO, ""))
        ingresar(auth, MARTA)
        assertEquals(setOf(contrato, licencia), repo.observarTodos().first().map { it.id }.toSet())
        assertNotNull(auth.registrar(datos(8, "Otro", "otro@cmq.test", RolDemo.FUNCIONARIO, "Salud Norte"), CLAVE))
        assertTrue(runCatching { repo.guardar(documento("Contrato propio", "Contrato", titular.id)) }.isFailure)
        ingresar(auth, DIEGO)
        assertTrue(repo.observarTodos().first().isEmpty())
        assertNull(repo.observarPorId(contrato).first())
        assertTrue(repo.observarHistorial(contrato).first().isEmpty())
        assertTrue(runCatching { repo.actualizar(documento("Otro", "Contrato", titular.id).copy(id = contrato)) }.isFailure)
        ingresar(auth, JEFATURA)
        val resumenLicencia = requireNotNull(repo.observarPorId(licencia).first())
        assertTrue(resumenLicencia.soloEstado)
        assertEquals("Licencia médica", resumenLicencia.nombre)
        assertEquals("", resumenLicencia.descripcion)
        assertTrue(repo.observarHistorial(licencia).first().isEmpty())
        assertTrue(runCatching { repo.revisar(licencia, null, ReglasRevision.APROBADO, "") }.isFailure)
        ingresar(auth, GESTION)
        assertNotNull(repo.observarPorId(contrato).first())
        assertNull(repo.observarPorId(licencia).first())
        ingresar(auth, SOPORTE)
        assertTrue(repo.observarTodos().first().isEmpty())
        assertNull(repo.observarPorId(licencia).first())
        assertFalse(repo.observarAuditoriaGlobal().first().any { it.documentoNombre.contains("reservado") })
        assertNull(auth.cambiarEstado(SOPORTE, MARTA, false))
        auth.cerrarSesion()
        assertNotNull(auth.iniciarSesion(MARTA, CLAVE))
        assertNull(auth.sesionActual())
    }

    @Test
    fun rf12ConservaVigenciaNotificaYRegistraReenvio() = enMemoria { auth, db, archivos ->
        crearCuentas(auth)
        val repo = DocumentoRepository(db, auth, archivos)
        ingresar(auth, RRHH)
        val titular = auth.titularesDisponibles().single { it.correo == MARTA }
        val id = repo.guardar(documento("Contrato original", "Contrato", titular.id)).toInt()
        assertTrue(repo.revisar(id, null, ReglasRevision.APROBADO, ""))
        ingresar(auth, MARTA)
        val vigente = requireNotNull(repo.observarPorId(id).first())
        assertTrue(repo.actualizar(vigente.copy(nombre = "Contrato corregido")))
        val borrador = repo.observarCambios(id).first().single()
        assertEquals(vigente, repo.observarPorId(id).first())
        assertTrue(runCatching { repo.actualizar(vigente.copy(nombre = "Otra corrección")) }.isFailure)
        ingresar(auth, JEFATURA)
        assertTrue(runCatching { repo.revisar(id, borrador.id, ReglasRevision.APROBADO, "") }.isFailure)
        ingresar(auth, RRHH)
        assertTrue(runCatching { repo.revisar(id, borrador.id, ReglasRevision.RECHAZADO, "") }.isFailure)
        assertTrue(repo.revisar(id, borrador.id, ReglasRevision.RECHAZADO, "Falta respaldo"))
        ingresar(auth, MARTA)
        val aviso = repo.observarSeguimiento().first().single().cambio
        assertEquals("Falta respaldo", aviso.motivo)
        assertEquals(ReglasRevision.RECHAZADO, aviso.estado)
        assertNotNull(aviso.fechaRevision)
        assertEquals("Paula Rojas", aviso.revisorNombre)
        assertEquals(vigente, repo.observarPorId(id).first())
        assertTrue(repo.actualizar(vigente.copy(nombre = "Contrato con respaldo"), aviso.id))
        val reenvio = repo.observarCambios(id).first().first()
        assertEquals(aviso.id, reenvio.reenvioDe)
        ingresar(auth, RRHH)
        assertTrue(repo.revisar(id, reenvio.id, ReglasRevision.APROBADO, "Respaldo revisado"))
        assertFalse(repo.revisar(id, null, ReglasRevision.RECHAZADO, "Ya resuelto"))
        ingresar(auth, MARTA)
        assertEquals("Contrato con respaldo", repo.observarPorId(id).first()?.nombre)
        assertEquals("Contrato original", repo.observarCambios(id).first().first().anterior.nombre)
        assertEquals(setOf(ReglasRevision.APROBADO, ReglasRevision.RECHAZADO),
            repo.observarCambios(id).first().map { it.estado }.toSet())
    }

    @Test
    fun recursosHumanosRectificaYRetiraUnaVersionPublicadaSinPerderHistorial() = enMemoria { auth, db, archivos ->
        crearCuentas(auth)
        val repo = DocumentoRepository(db, auth, archivos)
        val dao = db.documentoDao()
        ingresar(auth, GESTION)
        val marta = auth.titularesDisponibles().single { it.correo == MARTA }
        assertEquals(listOf("Contrato", "Anexo laboral", "Certificado", "Permiso"), repo.tiposDeCarga())
        val id = repo.guardar(documento("Anexo de ensayo", "Anexo laboral", marta.id)).toInt()
        ingresar(auth, RRHH)
        assertTrue(repo.revisar(id, null, ReglasRevision.APROBADO, ""))

        ingresar(auth, GESTION)
        val inicial = requireNotNull(repo.observarPorId(id).first())
        assertTrue(repo.actualizar(inicial.copy(nombre = "Anexo de ensayo corregido")))
        val pendiente = requireNotNull(dao.cambioPendiente(id))
        ingresar(auth, RRHH)
        assertTrue(runCatching {
            repo.rectificarDecision(id, inicial.estado, inicial.fechaModificacion, "Hay una propuesta en curso")
        }.isFailure)
        assertTrue(repo.revisar(id, pendiente.id, ReglasRevision.APROBADO, ""))
        val aprobado = requireNotNull(dao.buscarPorId(id))

        ingresar(auth, GESTION)
        assertTrue(repo.observarDecisionesDocumento().first().isEmpty())
        assertTrue(runCatching { repo.eliminar(aprobado) }.isFailure)
        assertTrue(runCatching {
            repo.rectificarDecision(id, aprobado.estado, aprobado.fechaModificacion, "Decisión de ensayo")
        }.isFailure)
        ingresar(auth, JEFATURA)
        assertFalse(repo.puedeRevisar(aprobado))
        assertTrue(runCatching {
            repo.rectificarDecision(id, aprobado.estado, aprobado.fechaModificacion, "Fuera de competencia")
        }.isFailure)

        ingresar(auth, RRHH)
        assertTrue(runCatching {
            repo.rectificarDecision(id, aprobado.estado, aprobado.fechaModificacion, "  ")
        }.isFailure)
        assertTrue(repo.rectificarDecision(id, aprobado.estado, aprobado.fechaModificacion, "Aprobación por error"))
        val rechazado = requireNotNull(dao.buscarPorId(id))
        assertEquals(ReglasRevision.RECHAZADO, rechazado.estado)
        assertEquals("Aprobación por error", rechazado.observacionRevision)
        assertEquals(aprobado.contenido(), rechazado.contenido())
        assertEquals(ReglasRevision.APROBADO, dao.buscarCambio(pendiente.id)?.estado)
        ingresar(auth, GESTION)
        assertEquals(rechazado, repo.observarDecisionesDocumento().first().single())
        ingresar(auth, RRHH)
        assertTrue(repo.rectificarDecision(id, rechazado.estado, rechazado.fechaModificacion, "Respaldo confirmado"))
        val rectificado = requireNotNull(dao.buscarPorId(id))
        assertEquals(ReglasRevision.APROBADO, rectificado.estado)
        assertTrue(runCatching {
            repo.rectificarDecision(id, aprobado.estado, aprobado.fechaModificacion, "Vista desactualizada")
        }.isFailure)
        val decisiones = dao.observarHistorial(id).first().filter { it.accion == "RECTIFICACIÓN" }
        assertEquals(2, decisiones.size)
        assertTrue(decisiones.any { it.descripcion.contains("Aprobado → Rechazado") && it.descripcion.contains("Aprobación por error") })
        assertTrue(decisiones.any { it.descripcion.contains("Rechazado → Aprobado") && it.actorCorreo == RRHH })

        repo.eliminar(rectificado)
        assertNull(repo.observarPorId(id).first())
        val papelera = repo.observarPapelera().first().single()
        assertEquals(ReglasRevision.APROBADO, papelera.documento.estado)
        assertFalse(papelera.admiteBorradoDefinitivo)
        assertFalse(repo.borrarDefinitivamente(id))
        assertTrue(dao.buscarExpirados(PapeleraRetencion.venceEn(requireNotNull(papelera.documento.deletedAt))).isEmpty())
        assertTrue(repo.restaurar(id))
        val restaurado = requireNotNull(dao.buscarPorId(id))
        assertTrue(restaurado.fechaModificacion > papelera.documento.fechaModificacion)
        assertEquals(rectificado, restaurado.copy(fechaModificacion = rectificado.fechaModificacion))
        assertEquals(ReglasRevision.APROBADO, dao.buscarCambio(pendiente.id)?.estado)
        assertTrue(repo.observarHistorial(id).first().map { it.accion }
            .containsAll(listOf("ELIMINACIÓN", "RESTAURACIÓN")))
    }

    @Test
    fun jefaturaRectificaPermisosDeSuUnidadYRecursosHumanosGestionaPapelera() = enMemoria { auth, db, archivos ->
        crearCuentas(auth)
        val repo = DocumentoRepository(db, auth, archivos)
        val dao = db.documentoDao()
        ingresar(auth, MARTA)
        assertEquals(listOf("Permiso"), repo.tiposDeCarga())
        val marta = requireNotNull(auth.sesionActual())
        val id = repo.guardar(documento("Permiso de su unidad", "Permiso", marta.id)).toInt()
        ingresar(auth, DIEGO)
        val diego = requireNotNull(auth.sesionActual())
        val otraUnidad = repo.guardar(documento("Permiso de otra unidad", "Permiso", diego.id)).toInt()
        ingresar(auth, RRHH)
        assertTrue(repo.revisar(otraUnidad, null, ReglasRevision.APROBADO, ""))

        ingresar(auth, JEFATURA)
        assertTrue(repo.revisar(id, null, ReglasRevision.APROBADO, ""))
        val aprobado = requireNotNull(dao.buscarPorId(id))
        assertFalse(repo.puedeSolicitar(aprobado))
        assertTrue(repo.rectificarDecision(id, aprobado.estado, aprobado.fechaModificacion, "Fecha incorrecta"))
        val rechazado = requireNotNull(dao.buscarPorId(id))
        assertEquals(ReglasRevision.RECHAZADO, rechazado.estado)
        assertTrue(runCatching { repo.eliminar(rechazado) }.isFailure)

        val ajeno = requireNotNull(dao.buscarPorId(otraUnidad))
        assertNull(repo.observarPorId(ajeno.id).first())
        assertTrue(runCatching {
            repo.rectificarDecision(ajeno.id, ajeno.estado, ajeno.fechaModificacion, "Otro equipo")
        }.isFailure)

        ingresar(auth, RRHH)
        repo.eliminar(rechazado)
        val retirado = requireNotNull(dao.buscarPorId(id))
        assertTrue(repo.restaurar(id))
        val restaurado = requireNotNull(dao.buscarPorId(id))
        assertTrue(restaurado.fechaModificacion > retirado.fechaModificacion)
        assertEquals(rechazado, restaurado.copy(fechaModificacion = rechazado.fechaModificacion))
    }

    @Test
    fun avisosDocumentalesRespetanUnidadTipoYTitular() = enMemoria { auth, db, archivos ->
        crearCuentas(auth)
        val repo = DocumentoRepository(db, auth, archivos)
        val viewModel = DocumentoViewModel(repo)

        ingresar(auth, MARTA)
        val marta = requireNotNull(auth.sesionActual())
        val permisoNorte = repo.guardar(documento("Permiso Norte", "Permiso", marta.id)).toInt()
        ingresar(auth, DIEGO)
        val diego = requireNotNull(auth.sesionActual())
        val permisoSur = repo.guardar(documento("Permiso Sur", "Permiso", diego.id)).toInt()
        ingresar(auth, GESTION)
        val certificado = repo.guardar(documento("Certificado de ensayo", "Certificado", marta.id)).toInt()

        ingresar(auth, JEFATURA)
        val jefatura = requireNotNull(auth.sesionActual())
        assertEquals(listOf(permisoNorte), viewModel.documentosPorRevisar.first().map { it.id })
        assertEquals(listOf("Permiso pendiente de revisión"), viewModel.avisosDocumentales(jefatura.id).first().map { it.mensaje })

        ingresar(auth, RRHH)
        val recursosHumanos = requireNotNull(auth.sesionActual())
        assertEquals(setOf(permisoNorte, permisoSur, certificado), viewModel.documentosPorRevisar.first().map { it.id }.toSet())
        assertEquals(3, viewModel.avisosDocumentales(recursosHumanos.id).first().size)
        assertTrue(repo.revisar(permisoNorte, null, ReglasRevision.APROBADO, ""))
        assertTrue(repo.revisar(certificado, null, ReglasRevision.RECHAZADO, "Falta respaldo"))

        ingresar(auth, MARTA)
        assertTrue(viewModel.documentosPorRevisar.first().isEmpty())
        assertEquals(setOf("Documento aprobado", "Documento rechazado"),
            viewModel.avisosDocumentales(marta.id).first().map { it.mensaje }.toSet())

        ingresar(auth, GESTION)
        val administrativo = requireNotNull(auth.sesionActual())
        assertEquals("Documento rechazado", viewModel.avisosDocumentales(administrativo.id).first().single().mensaje)

        ingresar(auth, DIEGO)
        assertTrue(viewModel.avisosDocumentales(diego.id).first().isEmpty())
        ingresar(auth, SOPORTE)
        val admin = requireNotNull(auth.sesionActual())
        assertTrue(viewModel.avisosDocumentales(admin.id).first().isEmpty())
    }

    @Test
    fun restaurarBorradorYReintentarRegistroConservaUnaSolaCopia() = enMemoria { auth, db, archivos ->
        crearCuentas(auth)
        ingresar(auth, RRHH)
        val repo = DocumentoRepository(db, auth, archivos)
        val titular = auth.titularesDisponibles().single { it.correo == MARTA }
        val contrato = repo.guardar(documento("Contrato vigente", "Contrato", titular.id).copy(fechaLimite = 20800)).toInt()
        val adjunto = pdfDemostracion()
        val borrador = DocumentoFormUiState(nombre = "Anexo con respaldo", tipo = "Anexo laboral",
            titularId = titular.id, contratoId = contrato,
            adjuntos = listOf(AdjuntoDocumento(Uri.fromFile(adjunto).toString(), "Anexo.pdf")))
        val clave = "borrador-de-ensayo"
        val operacion = UUID.randomUUID().toString()
        assertTrue(BorradoresDocumento(archivos).guardar(clave, borrador, operacion, enDisco = true))
        val restaurado = requireNotNull(BorradoresDocumento(archivos).leer(clave))
        assertEquals(contrato, restaurado.formulario.contratoId)
        assertEquals(borrador.adjuntos, restaurado.formulario.adjuntos)
        assertTrue(BorradoresDocumento(archivos).urisAdjuntas().contains(borrador.adjuntos.single().uri))
        val anexo = documento(restaurado.formulario.nombre, restaurado.formulario.tipo, titular.id)
            .copy(contratoId = restaurado.formulario.contratoId, adjuntos = restaurado.formulario.adjuntos)
        val id = repo.guardar(anexo, restaurado.operacion)
        assertEquals(id, repo.guardar(anexo, restaurado.operacion))
        assertEquals(contrato, repo.observarPorId(id.toInt()).first()?.contratoId)
        assertEquals(2, repo.observarTodos().first().size)
        assertEquals(20800L, repo.observarPorId(contrato).first()?.fechaLimite)
    }

    @Test
    fun contactoYEdicionAdministrativaMantienenElTitularDelDocumento() = enMemoria { auth, db, archivos ->
        crearCuentas(auth)
        val repo = DocumentoRepository(db, auth, archivos)
        ingresar(auth, RRHH)
        val titular = auth.titularesDisponibles().single { it.correo == MARTA }
        val id = repo.guardar(documento("Contrato para perfil", "Contrato", titular.id)).toInt()
        ingresar(auth, MARTA)
        val correoNuevo = "marta.actualizada@cmq.test"
        assertNull(auth.actualizarContacto("+56980010777", ""))
        assertEquals(MARTA, auth.sesionActual()?.correo)
        assertNotNull(auth.cambiarCorreo(MARTA, MARTA, correoNuevo))
        ingresar(auth, SOPORTE)
        assertNotNull(auth.cambiarCorreo(SOPORTE, MARTA, RRHH))
        assertNull(auth.cambiarCorreo(SOPORTE, MARTA, correoNuevo))
        assertTrue(auth.listarAuditoria(SOPORTE).any { it.descripcion.contains(correoNuevo) })
        ingresar(auth, correoNuevo)
        assertEquals(correoNuevo, auth.sesionActual()?.correo)
        assertEquals(titular.id, auth.sesionActual()?.id)
        assertNotNull(repo.observarPorId(id).first())
        val datos = DatosOficialesCuenta("Marta", "Suárez", "Ficticio", rut(51), "Valparaíso", "Viña del Mar")
        assertNotNull(auth.actualizarDatosOficiales(correoNuevo, correoNuevo, datos))
        ingresar(auth, RRHH)
        assertNotNull(auth.actualizarDatosOficiales(RRHH, correoNuevo, datos))
        assertNotNull(auth.actualizarDatosOficiales(SOPORTE, correoNuevo, datos))
        ingresar(auth, SOPORTE)
        val anteriores = auth.listarCuentas(SOPORTE).single { it.correo == correoNuevo }.datos
        assertNotNull(auth.actualizarDatosOficiales(SOPORTE, correoNuevo, datos.copy(comuna = "Arica")))
        assertNotNull(auth.actualizarDatosOficiales(SOPORTE, correoNuevo, datos.copy(rut = rut(4))))
        assertEquals(anteriores, auth.listarCuentas(SOPORTE).single { it.correo == correoNuevo }.datos)
        assertNull(auth.actualizarDatosOficiales(SOPORTE, correoNuevo, datos))
        assertTrue(auth.listarAuditoria(SOPORTE).any { "región y comuna" in it.descripcion })
        ingresar(auth, correoNuevo)
        assertEquals("Marta Suárez", auth.sesionActual()?.nombre)
        assertEquals(titular.id, auth.sesionActual()?.id)
        assertEquals("Marta Suárez", repo.observarPorId(id).first()?.funcionario)
        val perfil = requireNotNull(auth.perfilActual())
        assertEquals("Valparaíso", perfil.region)
        assertEquals("Viña del Mar", perfil.comuna)
        assertEquals(cl.duoc.cmqsalud.model.ValidacionRut.normalizado(datos.rut), perfil.rut)
    }

    @Test
    fun migracionConservaDocumentoYAuditoriaSinAsignarTitular() {
        val nombre = "migracion_${UUID.randomUUID()}.db"
        try {
            val configuracion = SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(nombre).callback(object : SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("""CREATE TABLE documentos (
                          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, nombre TEXT NOT NULL,
                          descripcion TEXT NOT NULL DEFAULT '', tipo TEXT NOT NULL, funcionario TEXT NOT NULL,
                          estado TEXT NOT NULL, adjuntoUri TEXT, adjuntoNombre TEXT, fechaCarga INTEGER NOT NULL,
                          fechaModificacion INTEGER NOT NULL DEFAULT 0, deletedAt INTEGER,
                          observacionRevision TEXT NOT NULL DEFAULT '', revisadoPor TEXT, fechaRevision INTEGER
                        )""")
                        db.execSQL("""CREATE TABLE auditoria_documentos (
                          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, documentoId INTEGER NOT NULL,
                          documentoNombre TEXT NOT NULL, actorCorreo TEXT NOT NULL, actorNombre TEXT NOT NULL,
                          accion TEXT NOT NULL, descripcion TEXT NOT NULL, fecha INTEGER NOT NULL
                        )""")
                        db.execSQL("CREATE INDEX index_auditoria_documentos_documentoId ON auditoria_documentos (documentoId)")
                        db.execSQL("""INSERT INTO documentos (id,nombre,tipo,funcionario,estado,fechaCarga,fechaModificacion,
                            adjuntoUri,adjuntoNombre) VALUES (1,'Contrato anterior','Contrato','Nombre histórico','Aprobado',1,2,
                            'content://ensayo/adjunto','Anexo histórico.pdf')""")
                        db.execSQL("""INSERT INTO auditoria_documentos (documentoId,documentoNombre,actorCorreo,
                            actorNombre,accion,descripcion,fecha)
                            VALUES (1,'Contrato anterior','anterior@cmq.test','Archivo','CREACIÓN','Registro previo',1)""")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                }).build()
            FrameworkSQLiteOpenHelperFactory().create(configuracion).use { it.writableDatabase }
            val db = CMQDatabase.abrir(context, nombre)
            try {
                    runBlocking {
                        val contrato = requireNotNull(db.documentoDao().buscarPorId(1))
                        assertEquals("Contrato anterior", contrato.nombre)
                        assertEquals(2L, contrato.fechaModificacion)
                        assertNull(contrato.titularId)
                        assertFalse(contrato.antecedenteSensible)
                        assertEquals("Anexo histórico.pdf", contrato.archivos().single().nombre)
                        assertEquals(1, db.documentoDao().observarHistorial(1).first().size)
                        assertTrue(db.documentoDao().observarCambiosDocumento(1).first().isEmpty())
                    }
            } finally { db.close() }
        } finally { context.deleteDatabase(nombre) }
    }

    @Test
    fun publicacionDePruebaIncluyeSoloCuentasFicticias() = enMemoria { auth, _, _ ->
        val admin = "soporte@cmq.test.dominio.cl"
        assertNull(auth.registrar(datos(1, "Soporte", admin, RolDemo.ADMINISTRADOR, ""), CLAVE, configurar = true))
        assertNull(auth.registrar(datos(2, "Titular", MARTA, RolDemo.FUNCIONARIO, "Unidad de prueba"), CLAVE))

        val publica = auth.cuentasParaEquipo(admin, soloCuentasFicticias = true)
        assertEquals(listOf(MARTA), publica.cuentas.map { it.correo })
        assertEquals(setOf(admin, MARTA), auth.cuentasParaEquipo(admin).cuentas.map { it.correo }.toSet())
    }

    @Test
    fun publicacionSoloConfirmaElLoteEnviadoALaSalaCorrespondiente() = enMemoria { auth, _, _ ->
        crearCuentas(auth)
        val url = "https://prueba.cmq.test/"
        val primero = auth.cuentasParaEquipo(SOPORTE)
        auth.confirmarPublicacion(url, primero)
        assertTrue(auth.publicacionesPendientes(SOPORTE, url).isEmpty())
        assertNull(auth.cambiarEstado(SOPORTE, RRHH, false))
        auth.confirmarPublicacion(url, primero)
        assertEquals(setOf(RRHH), auth.publicacionesPendientes(SOPORTE, url))
        auth.confirmarPublicacion(url, auth.cuentasParaEquipo(SOPORTE))
        assertTrue(auth.publicacionesPendientes(SOPORTE, url).isEmpty())
        assertEquals(6, auth.publicacionesPendientes(SOPORTE, "https://otra.cmq.test/").size)
    }

    @Test
    fun historialYLecturaIndividualSeSeparanPorCuenta() = enMemoria { auth, _, _ ->
        crearCuentas(auth)
        val admin = requireNotNull(auth.sesionActual()).id
        auth.anotarIngreso("Local")
        auth.marcarAvisoVisto(admin, "movimiento-1/100")
        ingresar(auth, MARTA)
        auth.marcarAvisoVisto(admin, "movimiento-2/100")
        assertTrue(auth.historialLocal().isEmpty())
        assertTrue(auth.lecturaAvisos().vistos.isEmpty())
        ingresar(auth, SOPORTE)
        assertEquals(setOf("movimiento-1/100"), auth.lecturaAvisos().vistos)
        assertEquals(1, auth.historialLocal().size)
    }

    @Test
    fun informeConTreceDocumentosGeneraDosPaginas() {
        val archivo = File.createTempFile("cmq-ensayo", ".pdf", context.cacheDir)
        try {
            val docs = List(13) { documento("Certificado $it", "Certificado", "Ensayo").copy(id = it + 1) }
            archivo.outputStream().use { cl.duoc.cmqsalud.data.escribirInforme(docs, it, false) }
            val descriptor = android.os.ParcelFileDescriptor.open(archivo, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            val pdf = android.graphics.pdf.PdfRenderer(descriptor)
            try { assertEquals(2, pdf.pageCount) } finally { pdf.close() }
        } finally { archivo.delete() }
    }

    @Test
    fun prepararEscenarioVideo() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("cmqDemo") == "si")
        val auth = AuthRepository(context)
        check(auth.requiereConfiguracion()) { "Usa una instalación VcM de ensayo vacía." }
        runBlocking {
            crearCuentas(auth)
            val repo = DocumentoRepository(CMQDatabase.getInstance(context), auth, context)
            ingresar(auth, RRHH)
            val titulares = auth.titularesDisponibles().associateBy { it.correo }
            val marta = titulares.getValue(MARTA).id
            val pdf = pdfDemostracion()
            val contrato = repo.guardar(documento("Contrato laboral", "Contrato", marta).copy(
                descripcion = "Folio ficticio 042. Jornada vigente: 30 horas semanales.",
                adjuntoUri = Uri.fromFile(pdf).toString(), adjuntoNombre = "Contrato_demo_042.pdf"
            )).toInt()
            assertTrue(repo.revisar(contrato, null, ReglasRevision.APROBADO, "Vigente"))
            val certificado = repo.guardar(documento("Certificado laboral", "Certificado", marta)).toInt()
            assertTrue(repo.revisar(certificado, null, ReglasRevision.APROBADO, ""))
            repo.guardar(documento("Permiso de capacitación", AlcanceDocumental.PERMISO, marta))
            repo.guardar(documento("Documento de otra unidad", "Contrato", titulares.getValue(DIEGO).id))
            ingresar(auth, SOPORTE)
        }
    }

    private fun pdfDemostracion(): File {
        val archivo = File(context.filesDir, "adjunto_demo_contrato.pdf")
        val pdf = PdfDocument()
        try {
            val pagina = pdf.startPage(PdfDocument.PageInfo.Builder(580, 740, 1).create())
            val pintura = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 54, 72); textSize = 28f }
            pagina.canvas.drawText("Contrato laboral de demostración", 44f, 92f, pintura)
            pintura.textSize = 17f
            listOf(
                "Folio ficticio 042",
                "Funcionaria de prueba: Marta Vega",
                "Jornada vigente: 30 horas semanales",
                "Ejemplo académico. Sin datos personales reales."
            ).forEachIndexed { i, linea -> pagina.canvas.drawText(linea, 44f, 156f + i * 27f, pintura) }
            pdf.finishPage(pagina)
            archivo.outputStream().use(pdf::writeTo)
        } finally { pdf.close() }
        return archivo
    }

    private fun enMemoria(test: suspend (AuthRepository, CMQDatabase, Context) -> Unit) {
        val identificador = "hito2_test_${UUID.randomUUID()}"
        val env = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String?, mode: Int) =
                baseContext.getSharedPreferences(identificador, mode)
        }
        try {
            val db = Room.inMemoryDatabaseBuilder(context, CMQDatabase::class.java).build()
            try {
                runBlocking { test(AuthRepository(env), db, env) }
            } finally { db.close() }
        } finally { context.deleteSharedPreferences(identificador) }
    }

    private fun crearCuentas(auth: AuthRepository) {
        val admin = datos(1, "Isabel", SOPORTE, RolDemo.ADMINISTRADOR, "")
        assertNull(auth.registrar(admin, CLAVE, configurar = true))
        assertNotNull(auth.registrar(admin, CLAVE, configurar = true))
        assertNull(auth.registrar(datos(2, "Paula", RRHH, RolDemo.RECURSOS_HUMANOS, "")
            .copy(apellidoPaterno = "Rojas", accesoSensible = true), CLAVE))
        assertNull(auth.registrar(datos(3, "Marta", MARTA, RolDemo.FUNCIONARIO, "Salud Norte")
            .copy(apellidoPaterno = "Vega"), CLAVE))
        assertNull(auth.registrar(datos(4, "Diego", DIEGO, RolDemo.FUNCIONARIO, "Salud Sur"), CLAVE))
        assertNull(auth.registrar(datos(5, "Camila", JEFATURA, RolDemo.JEFATURA, "Salud Norte"), CLAVE))
        assertNull(auth.registrar(datos(6, "Laura", GESTION, RolDemo.ADMINISTRATIVO, "Salud Norte"), CLAVE))
        assertEquals(SOPORTE, auth.sesionActual()?.correo)
    }

    private fun datos(n: Int, nombre: String, correo: String, rol: RolDemo, unidad: String) =
        DatosRegistroUsuario(nombre, "Soto", "Ficticio", rut(n), correo, "+56980010${n.toString().padStart(3,'0')}",
            "", "Valparaíso", "Quilpué", rol, unidad, ContratoDemo.INDEFINIDO)

    private fun ingresar(auth: AuthRepository, correo: String) {
        auth.cerrarSesion()
        assertNull(auth.iniciarSesion(correo, CLAVE))
    }

    private fun documento(nombre: String, tipo: String, titular: String) =
        Documento(nombre = nombre, tipo = tipo, funcionario = "", titularId = titular)

    private fun rut(n: Int): String {
        val base = (19_000_000 + n).toString()
        val suma = base.reversed().mapIndexed { i, c -> c.digitToInt() * (2 + i % 6) }.sum()
        val verificador = when (val resto = 11 - suma % 11) { 11 -> "0"; 10 -> "K"; else -> resto.toString() }
        return "$base-$verificador"
    }

    private companion object {
        const val SOPORTE = "soporte@cmq.test"
        const val RRHH = "personas@cmq.test"
        const val MARTA = "marta@cmq.test"
        const val DIEGO = "diego@cmq.test"
        const val JEFATURA = "jefatura@cmq.test"
        const val GESTION = "gestion@cmq.test"
        const val CLAVE = "Ensayo2026"
    }
}
