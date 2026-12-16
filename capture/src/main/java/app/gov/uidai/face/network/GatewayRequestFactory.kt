package app.gov.uidai.face.network

import app.gov.uidai.face.crypto.EnvelopeCipher
import app.gov.uidai.face.crypto.GatewayKeyStore
import java.util.UUID

class GatewayRequestFactory(
    private val deviceIdProvider: DeviceIdProvider,
    private val keyStore: GatewayKeyStore,
    private val envelope: EnvelopeCipher
) {

    /**
     * ONE string for header.timestamp AND the crypto ts. Must be >= 16 chars.
     * TODO: copy exactly what Mitra passes into encryptRequestData(data, timestamp).
     */
    fun timestamp(): String = TODO("Match Mitra's timestamp string")

    fun encrypted(action: GatewayAction, plain: ByteArray): ProcessRequest {
        val ts = timestamp()
        val sealed = envelope.seal(plain, ts)
        return ProcessRequest(
            header = header(action, ts),
            payload = RequestPayload(
                metadata = PayloadMetadata(
                    sessionKey = sealed.sessionKey,
                    iv = sealed.iv,
                    hmac = sealed.hmac,
                    thumbprint = sealed.thumbprint
                ),
                data = sealed.data
            )
        )
    }

    // NONCE. TODO: payload encoding (proto vs JSON) from Mitra.
    fun unencrypted(action: GatewayAction, data: String): ProcessRequest =
        ProcessRequest(header(action, timestamp()), RequestPayload(metadata = null, data = data))

    private fun header(action: GatewayAction, ts: String) = RequestHeader(
        action = action.value,
        deviceId = deviceIdProvider.deviceId,
        messageId = UUID.randomUUID().toString(),
        timestamp = ts,
        certificate = keyStore.leafCertificateB64()
    )
}