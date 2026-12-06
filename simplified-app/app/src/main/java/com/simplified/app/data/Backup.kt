package com.simplified.app.data

import com.simplified.core.Json
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupError(val wrongPassphrase: Boolean, message: String) : Exception(message)

/**
 * A backup is a small JSON file. With a passphrase the calendar inside is AES-256-GCM encrypted
 * with a key made from the passphrase (PBKDF2-HMAC-SHA256), so it opens on any phone that knows the
 * passphrase and on none that doesn't. Without one it is plain JSON.
 */
object BackupCodec {
    private const val FORMAT = "simplified-backup"
    private const val ITERATIONS = 310_000
    private val AAD = "simplified-backup:v1".toByteArray()
    private val b64 = Base64.getEncoder()
    private val unb64 = Base64.getDecoder()

    private fun key(pass: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(pass, salt, iterations, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    fun encode(dataJson: String, passphrase: CharArray?): ByteArray {
        if (passphrase == null || passphrase.isEmpty()) {
            return ("{\"format\":\"$FORMAT\",\"version\":1,\"encrypted\":false,\"data\":$dataJson}").toByteArray(Charsets.UTF_8)
        }
        val rnd = SecureRandom()
        val salt = ByteArray(16).also { rnd.nextBytes(it) }
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(passphrase, salt, ITERATIONS), GCMParameterSpec(128, iv))
        c.updateAAD(AAD)
        val ct = c.doFinal(dataJson.toByteArray(Charsets.UTF_8))
        return Json.write(
            linkedMapOf(
                "format" to FORMAT, "version" to 1, "encrypted" to true,
                "kdf" to linkedMapOf("name" to "PBKDF2WithHmacSHA256", "iterations" to ITERATIONS, "salt" to b64.encodeToString(salt)),
                "iv" to b64.encodeToString(iv), "data" to b64.encodeToString(ct),
            ),
        ).toByteArray(Charsets.UTF_8)
    }

    @Suppress("UNCHECKED_CAST")
    private fun envelope(bytes: ByteArray): Map<String, Any?> {
        val m = try { Json.parse(String(bytes, Charsets.UTF_8)) as? Map<String, Any?> } catch (e: Exception) { null }
        if (m == null || m["format"] != FORMAT) throw BackupError(false, "This isn't a Simplified backup file.")
        return m
    }

    fun isEncrypted(bytes: ByteArray): Boolean = envelope(bytes)["encrypted"] == true

    @Suppress("UNCHECKED_CAST")
    fun decode(bytes: ByteArray, passphrase: CharArray?): String {
        val m = envelope(bytes)
        if (m["encrypted"] != true) {
            val data = m["data"] as? Map<String, Any?> ?: throw BackupError(false, "The backup file is damaged.")
            return Json.write(data)
        }
        if (passphrase == null || passphrase.isEmpty()) throw BackupError(true, "This backup is locked with a passphrase.")
        try {
            val kdf = m["kdf"] as Map<String, Any?>
            val salt = unb64.decode(kdf["salt"] as String)
            val iterations = (kdf["iterations"] as Number).toInt().coerceIn(1, 5_000_000)
            val iv = unb64.decode(m["iv"] as String)
            val ct = unb64.decode(m["data"] as String)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(passphrase, salt, iterations), GCMParameterSpec(128, iv))
            c.updateAAD(AAD)
            return String(c.doFinal(ct), Charsets.UTF_8)
        } catch (e: AEADBadTagException) {
            throw BackupError(true, "Wrong passphrase.")
        } catch (e: BackupError) {
            throw e
        } catch (e: Exception) {
            throw BackupError(false, "The backup file is damaged.")
        }
    }
}
