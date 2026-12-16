package app.gov.uidai.face.crypto

import java.io.ByteArrayInputStream
import java.security.Key
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.MGF1ParameterSpec
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/** Byte-compatible port of Mitra's Encrypter. Pure JVM. Every failure throws, nothing logged. */
object GatewayCrypto {

    private const val TAG_BITS = 128
    private const val IV_LEN = 12
    private const val AAD_LEN = 16

    // == android Base64.NO_WRAP. If Mitra's toBase64() is DEFAULT, change only this line.
    fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    // Accepts both NO_WRAP and DEFAULT (ignores line breaks).
    fun unb64(s: String): ByteArray = Base64.getMimeDecoder().decode(s)

    private val random = SecureRandom()

    fun newSessionKey(): ByteArray = ByteArray(32).also(random::nextBytes)

    fun tsBytes(ts: String): ByteArray {
        val b = ts.toByteArray(Charsets.UTF_8)
        require(b.size >= AAD_LEN) { "timestamp must be >= 16 bytes, was ${b.size}" }
        return b
    }

    fun ivOf(ts: String): ByteArray = tsBytes(ts).let { it.copyOfRange(it.size - IV_LEN, it.size) }
    private fun aadOf(ts: String): ByteArray = tsBytes(ts).let { it.copyOfRange(it.size - AAD_LEN, it.size) }

    /** = Mitra gcmEncryption(...).third : ciphertext || tag, no ts prefix. */
    fun gcmEncrypt(key: ByteArray, data: ByteArray, ts: String, useAad: Boolean): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, ivOf(ts)))
        if (useAad) c.updateAAD(aadOf(ts))
        return c.doFinal(data)
    }

    fun gcmDecrypt(key: ByteArray, data: ByteArray, iv: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        if (aad != null) c.updateAAD(aad)
        return c.doFinal(data)
    }

    /** Mitra encryptUsingPublicKey: OAEP SHA-256, MGF1-SHA256, label = IV. */
    fun wrapSessionKey(sessionKey: ByteArray, ts: String, publicKey: PublicKey): ByteArray {
        val spec = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified(ivOf(ts)))
        val c = Cipher.getInstance("RSA/ECB/OAEPPadding")
        c.init(Cipher.ENCRYPT_MODE, publicKey, spec)
        return c.doFinal(sessionKey)
    }

    /** Mitra response unwrap: OAEP SHA-256, MGF1-SHA1, empty label. Do not change to SHA256. */
    fun unwrapSessionKey(wrapped: ByteArray, privateKey: Key): ByteArray {
        val spec = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)
        val c = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        c.init(Cipher.DECRYPT_MODE, privateKey, spec)
        return c.doFinal(wrapped)
    }

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    /** Mitra getCertificateIdentifier: notAfter as yyyyMMdd GMT. */
    fun certificateIdentifier(cert: X509Certificate): String =
        SimpleDateFormat("yyyyMMdd", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("GMT") }
            .format(cert.notAfter)

    fun parseCert(pem: String): X509Certificate =
        CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(pem.trim().toByteArray())) as X509Certificate
}