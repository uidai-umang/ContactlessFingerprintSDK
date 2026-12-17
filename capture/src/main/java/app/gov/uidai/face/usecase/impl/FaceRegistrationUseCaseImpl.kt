package app.gov.uidai.face.usecase.impl

import app.gov.uidai.face.model.FaceRegistration
import app.gov.uidai.face.model.OtpSession
import app.gov.uidai.face.repository.FaceAuthRepository
import app.gov.uidai.face.usecase.FaceRegistrationUseCase
import app.gov.uidai.registration.data.remote.network.ApiResult
import javax.inject.Inject

class FaceRegistrationUseCaseImpl @Inject constructor(
    private val faceAuthRepository: FaceAuthRepository
) : FaceRegistrationUseCase {

    override suspend fun sendOtp(uid: String, mobile: String): ApiResult<OtpSession> {
        if (!UID_REGEX.matches(uid)) return ApiResult.Error("UID must be 12 digits")
        if (!MOBILE_REGEX.matches(mobile)) return ApiResult.Error("Mobile number must be 10 digits")
        return when (val nonce = faceAuthRepository.nonce()) {
            is ApiResult.Success -> faceAuthRepository.deviceVerify(uid, mobile)
            is ApiResult.Error -> nonce
        }
    }

    override suspend fun register(uid: String, otp: String, otpTxnId: String): ApiResult<FaceRegistration> {
        if (!UID_REGEX.matches(uid)) return ApiResult.Error("UID must be 12 digits")
        if (!OTP_REGEX.matches(otp)) return ApiResult.Error("OTP must be 4-6 digits")
        if (otpTxnId.isBlank()) return ApiResult.Error("Missing OTP transaction id")
        return faceAuthRepository.deviceRegistration(uid, otp, otpTxnId)
    }

    private companion object {
        val UID_REGEX = Regex("\\d{12}")
        val MOBILE_REGEX = Regex("\\d{10}")
        val OTP_REGEX = Regex("\\d{4,6}")
    }
}
