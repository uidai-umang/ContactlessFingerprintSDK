package app.gov.uidai.face.crypto

import app.gov.uidai.face.config.FaceConfig
import java.security.PublicKey
import java.security.cert.X509Certificate

/** Inner PID layer. Port of Mitra CaptureRequestHandler getData / getSkey / getHmac. */
class PidCipher internal constructor(private val publicKey: PublicKey, val ci: String) {

    constructor(config: FaceConfig) : this(
        GatewayCrypto.parseCert(if (config.staging) GatewayCerts.PID_STAGING else GatewayCerts.PID_PROD)
    )

    private constructor(cert: X509Certificate) : this(cert.publicKey, GatewayCrypto.certificateIdentifier(cert))

    class Sealed(val data: String, val sKey: String, val ci: String, val hmac: String)

    /** Serialise FaceData ONCE and pass those bytes. Inner layer: AAD ON; data has ts prefix, hmac doesn't. */
    fun seal(faceDataJson: ByteArray, ts: String): Sealed {
        val key = GatewayCrypto.newSessionKey()
        try {
            val tsBytes = GatewayCrypto.tsBytes(ts)
            val ct = GatewayCrypto.gcmEncrypt(key, faceDataJson, ts, useAad = true)
            val hmac = GatewayCrypto.gcmEncrypt(key, GatewayCrypto.sha256(faceDataJson), ts, useAad = true)
            return Sealed(
                data = GatewayCrypto.b64(tsBytes + ct),
                sKey = GatewayCrypto.b64(GatewayCrypto.wrapSessionKey(key, ts, publicKey)),
                ci = ci,
                hmac = GatewayCrypto.b64(hmac)
            )
        } finally {
            key.fill(0)
        }
    }
}