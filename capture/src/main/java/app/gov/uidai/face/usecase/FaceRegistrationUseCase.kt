package app.gov.uidai.face.usecase

import app.gov.uidai.face.model.FaceRegistration
import app.gov.uidai.face.model.OtpSession
import app.gov.uidai.registration.data.remote.network.ApiResult

interface FaceRegistrationUseCase {

    /** NONCE then DEVICEVERIFY. Start the SMS consent listener BEFORE calling this. */
    suspend fun sendOtp(uid: String, mobile: String): ApiResult<OtpSession>

    suspend fun register(uid: String, otp: String, otpTxnId: String): ApiResult<FaceRegistration>
}
