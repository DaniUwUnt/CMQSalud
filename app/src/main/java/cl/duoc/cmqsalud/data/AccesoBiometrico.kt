package cl.duoc.cmqsalud.data

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import androidx.biometric.BiometricManager
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class AccesoBiometrico(private val context: Context) {
    private val registro = AtomicFile(File(context.noBackupFilesDir, "acceso_biometrico.json"))

    private data class Datos(val id: String, val alias: String, val iv: ByteArray, val cifrado: ByteArray)

    class Operacion internal constructor(
        val id: String,
        val cipher: Cipher,
        val alta: Boolean,
        internal val alias: String,
        internal val cifrado: ByteArray = byteArrayOf()
    )

    fun disponible(): Boolean = BiometricManager.from(context)
        .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
        BiometricManager.BIOMETRIC_SUCCESS

    fun cuenta(): String? = leer()?.id

    fun prepararAlta(id: String): Operacion {
        check(disponible())
        val alias = "cmq_biometria_${UUID.randomUUID()}"
        val parametros = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            parametros.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        }
        return try {
            val generador = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generador.init(parametros.build())
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, generador.generateKey())
            Operacion(id, cipher, alta = true, alias)
        } catch (error: Exception) {
            borrarClave(alias)
            throw error
        }
    }

    fun prepararIngreso(): Operacion {
        check(disponible())
        val datos = checkNotNull(leer())
        val clave = almacen().getKey(datos.alias, null) as? SecretKey
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, checkNotNull(clave), GCMParameterSpec(128, datos.iv))
        return Operacion(datos.id, cipher, alta = false, datos.alias, datos.cifrado)
    }

    fun activar(operacion: Operacion, cipher: Cipher, prueba: ByteArray) {
        check(operacion.alta && cipher === operacion.cipher)
        val cifrado = cipher.doFinal(prueba)
        val anterior = leer()
        val datos = JSONObject()
            .put("id", operacion.id)
            .put("alias", operacion.alias)
            .put("iv", Base64.getEncoder().encodeToString(cipher.iv))
            .put("cifrado", Base64.getEncoder().encodeToString(cifrado))
        registro.escribir { it.write(datos.toString().toByteArray()) }
        anterior?.let { borrarClave(it.alias) }
    }

    fun comprobar(operacion: Operacion, cipher: Cipher, prueba: ByteArray): Boolean =
        !operacion.alta && cipher === operacion.cipher && leer()?.alias == operacion.alias &&
            java.security.MessageDigest.isEqual(cipher.doFinal(operacion.cifrado), prueba)

    fun cancelar(operacion: Operacion) {
        if (operacion.alta && leer()?.alias != operacion.alias) borrarClave(operacion.alias)
    }

    fun quitar() {
        val anterior = leer()
        registro.delete()
        anterior?.let { borrarClave(it.alias) }
    }

    private fun leer(): Datos? = runCatching {
        val datos = JSONObject(registro.readFully().decodeToString())
        Datos(datos.getString("id"), datos.getString("alias"),
            Base64.getDecoder().decode(datos.getString("iv")), Base64.getDecoder().decode(datos.getString("cifrado")))
    }.getOrNull()

    private fun almacen(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun borrarClave(alias: String) {
        runCatching { almacen().deleteEntry(alias) }
    }
}
