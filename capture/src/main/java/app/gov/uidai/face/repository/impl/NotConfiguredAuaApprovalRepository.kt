package app.gov.uidai.face.repository.impl

import app.gov.uidai.face.model.FaceAuthError
import app.gov.uidai.face.model.toApiError
import app.gov.uidai.face.repository.AuaApprovalRepository
import app.gov.uidai.registration.data.remote.network.ApiResult
import javax.inject.Inject

/** Placeholder for the server-side AUA approval API (UIDAI service), not bound while LocalAuaApprovalRepository is. */
class NotConfiguredAuaApprovalRepository @Inject constructor() : AuaApprovalRepository {

    override suspend fun approve(payloadJson: String): ApiResult<String> =
        FaceAuthError.ApprovalApiNotConfigured().toApiError()
}
