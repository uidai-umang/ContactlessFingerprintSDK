package app.gov.uidai.face.repository

import app.gov.uidai.face.model.FaceRegistration
import app.gov.uidai.face.model.OtpSession
import app.gov.uidai.registration.data.remote.network.ApiResult

interface FaceAuthRepository {

    /** Why the last Play Integrity request fell back to the dummy token (null = real token). Debug only. */
    val integrityError: String?

    suspend fun nonce(): ApiResult<Unit>

    /** Triggers the OTP SMS to [mobile]. Start the SMS consent listener BEFORE calling this. */
    suspend fun deviceVerify(uid: String, mobile: String): ApiResult<OtpSession>

    /** = Mitra DEVICEREGISTRATION. Stores session tokens + model keys. */
    suspend fun deviceRegistration(uid: String, otp: String, otpTxnId: String): ApiResult<FaceRegistration>
}
