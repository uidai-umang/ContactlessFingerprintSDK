package app.gov.uidai.face.repository

import app.gov.uidai.registration.data.remote.network.ApiResult

/** AUA side of device registration: verifies the SDK's registration payload and signs the approval. */
interface AuaApprovalRepository {

    /**
     * [payloadJson] is the SDK registration payload (RegistrationPayloadJson). Returns the signed
     * approval JSON for completeDeviceRegistration(), passed on unchanged. Neither is ever logged.
     */
    suspend fun approve(payloadJson: String): ApiResult<String>
}
