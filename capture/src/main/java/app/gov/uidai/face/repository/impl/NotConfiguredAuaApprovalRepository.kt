package app.gov.uidai.face.repository.impl

import app.gov.uidai.face.model.FaceAuthError
import app.gov.uidai.face.model.toApiError
import app.gov.uidai.face.repository.AuaApprovalRepository
import app.gov.uidai.registration.data.remote.network.ApiResult
import javax.inject.Inject

/** Bound until the AUA approval API is known. */
class NotConfiguredAuaApprovalRepository @Inject constructor() : AuaApprovalRepository {

    override suspend fun approve(payload: String): ApiResult<String> =
        FaceAuthError.ApprovalApiNotConfigured().toApiError()
}
