package app.gov.uidai.face.network

import com.google.gson.JsonElement

data class ProcessRequest(val header: RequestHeader, val payload: RequestPayload)

data class RequestHeader(
    val action: String,
    val deviceId: String,
    val messageId: String,
    val timestamp: String,          // TODO confirm String vs Long in Mitra
    val certificate: String,
    val osType: String = "ANDROID",
    val keyAlg: String = "RSA_OAEP",
    val langCode: String = "23"
)

data class RequestPayload(val metadata: PayloadMetadata?, val data: String)

data class PayloadMetadata(
    val keyAlg: String = "RSA_OAEP",
    val encAlg: String = "AES_256_GCM",
    val sessionKey: String,
    val iv: String,
    val hmac: String,
    val thumbprint: String
)

data class ProcessResponse(val header: JsonElement?, val payload: ResponsePayload?)

data class ResponsePayload(val metadata: PayloadMetadata?, val data: String?)