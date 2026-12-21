package app.gov.uidai.face.repository

import app.gov.uidai.face.model.FaceAuthResult
import app.gov.uidai.registration.data.remote.network.ApiResult

/** Submits the SDK's PID block for Aadhaar authentication. API pending from the UIDAI service team. */
interface PidAuthRepository {

    /** [pid] must be sent byte-for-byte as the SDK produced it: any change breaks its HMAC and signature. */
    suspend fun authenticate(uid: String, pid: String, txnId: String): ApiResult<FaceAuthResult>
}
