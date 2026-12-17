package app.gov.uidai.face.data.remote.network

import com.google.gson.JsonElement

data class ProcessRequest(val header: RequestHeader, val payload: RequestPayload)

data class RequestHeader(
    val action: String,
    val deviceId: String,
    val messageId: String,
    val timestamp: String,          // epoch ms string (NOT the crypto ts)
    val certificate: String,
    val osType: String = "ANDROID",
    val keyAlg: String = "RSA_OAEP",
    val langCode: String = "23"
)

data class RequestPayload(val metadata: PayloadMetadata, val data: String)

data class PayloadMetadata(
    val keyAlg: String,
    val encAlg: String,
    val sessionKey: String,
    val iv: String,
    val hmac: String,
    val thumbprint: String
) {
    companion object {
        val EMPTY = PayloadMetadata("", "", "", "", "", "")
    }
}

data class ProcessResponse(val header: JsonElement?, val payload: ResponsePayload?)

data class ResponsePayload(val metadata: PayloadMetadata?, val data: String?)

/** Mitra AcgErrorResponse. [requestId] is our X-Request-ID, filled in by GatewayCaller (not in the body). */
data class GatewayError(
    val code: String?,
    val message: String?,
    val messageLocal: String?,
    val pendingAuth: JsonElement?,
    @Transient val requestId: String? = null
)