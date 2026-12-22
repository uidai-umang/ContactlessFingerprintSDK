package app.gov.uidai.face.repository.impl

import app.gov.uidai.face.model.FaceAuthError
import app.gov.uidai.face.model.FaceAuthResult
import app.gov.uidai.face.model.toApiError
import app.gov.uidai.face.repository.PidAuthRepository
import app.gov.uidai.face.sdk.PidBlock
import app.gov.uidai.registration.data.remote.network.ApiResult
import javax.inject.Inject

/** Bound until the PID-auth API (and its reference ID) is known. */
class NotConfiguredPidAuthRepository @Inject constructor() : PidAuthRepository {

    override suspend fun authenticate(uid: String, pid: PidBlock, txnId: String): ApiResult<FaceAuthResult> =
        FaceAuthError.PidAuthApiNotConfigured().toApiError()
}
