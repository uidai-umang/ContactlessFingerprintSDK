package app.gov.uidai.face.repository.impl

import app.gov.uidai.face.model.FaceAuthResult
import app.gov.uidai.face.repository.PidAuthRepository
import app.gov.uidai.face.sdk.PidBlock
import app.gov.uidai.registration.data.remote.network.ApiResult
import javax.inject.Inject

/**
 * DEBUG BUILDS ONLY (lives in `src/debug`, so it is not compiled into release).
 *
 * Stands in for UIDAI PID authentication so the participant flow can be exercised end to end:
 * the face is still captured for real by the SDK, then this returns
 * `FaceAuthResult(referenceId = "DEBUG-REF-<txnId>")` without sending the PID anywhere.
 *
 * To be replaced by the real UIDAI auth API (via the AUA service) once it exists; release builds
 * bind [NotConfiguredPidAuthRepository] until then (see the release `PidAuthBindingModule`).
 *
 * Never logs: the UID and PID are not read, stored or printed.
 */
class DebugFakePidAuthRepository @Inject constructor() : PidAuthRepository {

    override suspend fun authenticate(uid: String, pid: PidBlock, txnId: String): ApiResult<FaceAuthResult> =
        ApiResult.Success(FaceAuthResult(referenceId = "$REFERENCE_PREFIX$txnId"))

    companion object {
        const val REFERENCE_PREFIX = "DEBUG-REF-"
    }
}
