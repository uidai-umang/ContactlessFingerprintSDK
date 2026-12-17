package app.gov.uidai.face.crypto

import app.gov.uidai.face.config.FaceConfig
import app.gov.uidai.face.data.remote.network.PayloadMetadata
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.spec.MGF1ParameterSpec
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec
import java.security.interfaces.RSAPublicKey
import org.junit.Assert.assertTrue

class GatewayCryptoTest {

    private val ts = "2026-12-16T15:01:00.123"

    @Test fun thumbprintMatchesOpensslVector() {
        val env = EnvelopeCipher(FaceConfig(staging = true)) { error("unused") }
        assertEquals("BgWgIksdtpAYxfxi+gvwvsIZuaL3p5RNvhtxoucq3Oo=", env.thumbprint)
    }

    @Test fun pidCiIsCertExpiry() {
        assertEquals("20250825", PidCipher(FaceConfig(staging = true)).ci)
    }

    @Test fun gcmRoundTripWithAndWithoutAad() {
        val key = GatewayCrypto.newSessionKey()
        val msg = "hello".toByteArray()
        val tsb = ts.toByteArray()
        val withAad = GatewayCrypto.gcmEncrypt(key, msg, ts, useAad = true)
        assertArrayEquals(msg, GatewayCrypto.gcmDecrypt(key, withAad, GatewayCrypto.ivOf(ts), tsb.copyOfRange(tsb.size - 16, tsb.size)))
        val noAad = GatewayCrypto.gcmEncrypt(key, msg, ts, useAad = false)
        assertArrayEquals(msg, GatewayCrypto.gcmDecrypt(key, noAad, GatewayCrypto.ivOf(ts)))
    }

    @Test fun responseDecryptRoundTrip() {
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val key = GatewayCrypto.newSessionKey()
        val iv = ByteArray(12) { it.toByte() }
        val plain = """{"ok":true}""".toByteArray()
        fun gcm(d: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)); doFinal(d)
        }
        val wrapped = Cipher.getInstance("RSA/ECB/OAEPPadding").run {
            init(Cipher.ENCRYPT_MODE, kp.public, OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT))
            doFinal(key)
        }
        val meta = PayloadMetadata(
            keyAlg = "RSA_OAEP",
            encAlg = "AES_256_GCM",
            sessionKey = GatewayCrypto.b64(wrapped),
            iv = GatewayCrypto.b64(iv),
            hmac = GatewayCrypto.b64(gcm(GatewayCrypto.sha256(plain))),
            thumbprint = ""
        )
        val env = EnvelopeCipher(FaceConfig(staging = true)) { kp.private }
        assertArrayEquals(plain, env.open(GatewayCrypto.b64(gcm(plain)), meta))
    }

    @Test fun embeddingLength() {
        val bytes = GatewayCrypto.unb64(EmbeddingEncoder.encode(FloatArray(512)))
        assertEquals(64 + 2048, bytes.size)
    }

    @Test fun base64DefaultMatchesAndroidShape() {
        val s = GatewayCrypto.b64Default(ByteArray(200) { it.toByte() })
        assertTrue(s.endsWith("\n"))
        assertTrue(s.trimEnd('\n').split("\n").all { it.length <= 76 })
        assertArrayEquals(ByteArray(200) { it.toByte() }, GatewayCrypto.unb64(s))
    }

    @Test fun headerCertificateIs256PlusExponent() {
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val bytes = GatewayCrypto.unb64(GatewayCrypto.headerCertificate(kp.public as RSAPublicKey))
        assertEquals(256 + 3, bytes.size)   // modulus without sign byte + 0x010001
    }

    @Test fun cryptoTimestampIs19Chars() {
        assertEquals(19, GatewayCrypto.cryptoTimestamp().length)
    }
}