package app.gov.uidai.face.crypto

import app.gov.uidai.face.config.FaceConfig
import app.gov.uidai.face.data.remote.network.PayloadMetadata
import java.security.Key
import java.security.MessageDigest

/** Outer /omg/process envelope. Port of Mitra EncryptionService. */
class EnvelopeCipher(config: FaceConfig, private val privateKey: () -> Key) {

    private val serverCert = GatewayCrypto.parseCert(
        if (config.staging) GatewayCerts.ENVELOPE_STAGING else GatewayCerts.ENVELOPE_PROD
    )

    val thumbprint: String = GatewayCrypto.b64(
        GatewayCrypto.sha256(java.util.Base64.getDecoder().decode(GatewayCerts.THUMBPRINT_SOURCE_B64))
    )

    class Sealed(val data: String, val sessionKey: String, val hmac: String, val iv: String, val thumbprint: String)

    /** Outer layer: NO AAD, no ts prefix. */
    fun seal(plain: ByteArray, ts: String): Sealed {
        val key = GatewayCrypto.newSessionKey()
        try {
            val data = GatewayCrypto.gcmEncrypt(key, plain, ts, useAad = false)
            val hmac = GatewayCrypto.gcmEncrypt(key, GatewayCrypto.sha256(plain), ts, useAad = false)
            val wrapped = GatewayCrypto.wrapSessionKey(key, ts, serverCert.publicKey)
            return Sealed(
                data = GatewayCrypto.b64(data),
                sessionKey = GatewayCrypto.b64(wrapped),
                hmac = GatewayCrypto.b64(hmac),
                iv = GatewayCrypto.b64(GatewayCrypto.ivOf(ts)),
                thumbprint = thumbprint
            )
        } finally {
            key.fill(0)
        }
    }

    /** Returns raw plaintext bytes. */
    fun open(data: String, meta: PayloadMetadata): ByteArray {
        val key = GatewayCrypto.unwrapSessionKey(GatewayCrypto.unb64(meta.sessionKey), privateKey())
        try {
            val iv = GatewayCrypto.unb64(meta.iv)
            val plain = GatewayCrypto.gcmDecrypt(key, GatewayCrypto.unb64(data), iv)
            val hmac = GatewayCrypto.gcmDecrypt(key, GatewayCrypto.unb64(meta.hmac), iv)
            if (!MessageDigest.isEqual(hmac, GatewayCrypto.sha256(plain))) {
                throw SecurityException("Gateway response HMAC mismatch")
            }
            return plain
        } finally {
            key.fill(0)
        }
    }
}