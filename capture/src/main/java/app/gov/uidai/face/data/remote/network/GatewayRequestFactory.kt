package app.gov.uidai.face.data.remote.network

import app.gov.uidai.face.crypto.EnvelopeCipher
import app.gov.uidai.face.crypto.GatewayCrypto
import app.gov.uidai.face.crypto.GatewayKeyStore
import java.util.UUID

class GatewayRequestFactory(
    private val deviceIdProvider: DeviceIdProvider,
    private val keyStore: GatewayKeyStore,
    private val envelope: EnvelopeCipher
) {

    /** Encrypted actions. Crypto ts = ISO string; header ts = epoch ms (separate, as in Mitra). */
    fun encrypted(
        action: GatewayAction,
        plain: ByteArray,
        cryptoTs: String = GatewayCrypto.cryptoTimestamp()
    ): ProcessRequest {
        val sealed = envelope.seal(plain, cryptoTs)
        return ProcessRequest(
            header = header(action),
            payload = RequestPayload(
                metadata = PayloadMetadata(
                    keyAlg = "RSA_OAEP",
                    encAlg = "AES_256_GCM",
                    sessionKey = sealed.sessionKey,
                    iv = sealed.iv,
                    hmac = sealed.hmac,
                    thumbprint = sealed.thumbprint
                ),
                data = sealed.data
            )
        )
    }

    /** NONCE: protobuf bytes -> Base64.DEFAULT, all-empty metadata. */
    fun plain(action: GatewayAction, plain: ByteArray): ProcessRequest =
        ProcessRequest(header(action), RequestPayload(PayloadMetadata.EMPTY, GatewayCrypto.b64Default(plain)))

    private fun header(action: GatewayAction) = RequestHeader(
        action = action.value,
        deviceId = deviceIdProvider.deviceId,
        messageId = UUID.randomUUID().toString(),
        timestamp = System.currentTimeMillis().toString(),
        certificate = keyStore.headerCertificate()
    )
}