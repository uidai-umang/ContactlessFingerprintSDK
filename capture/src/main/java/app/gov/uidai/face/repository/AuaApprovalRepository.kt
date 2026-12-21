package app.gov.uidai.face.repository

import app.gov.uidai.registration.data.remote.network.ApiResult

/** AUA backend: verifies and signs the SDK's device-registration payload. API pending from the UIDAI service team. */
interface AuaApprovalRepository {

    /** [payload] is the SDK registration payload, sent unchanged. Returns the signed approval, opaque to us. */
    suspend fun approve(payload: String): ApiResult<String>
}
