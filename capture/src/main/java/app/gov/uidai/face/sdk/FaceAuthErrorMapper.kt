package app.gov.uidai.face.sdk

import app.gov.uidai.face.model.FaceAuthError
import com.uidai.faceauth.auths.AuthError

/**
 * SDK failures -> [FaceAuthError], by error code first, following UIDAI's error-code doc
 * (docs/4-error-codes.md of the SDK sample). The SDK message is never used: it is not
 * user-facing and is not ours to log.
 */
internal object FaceAuthErrorMapper {

    /** onFailure / init onError: [code] is the SDK errorCode, [error] its AuthError. */
    fun fromAuth(code: Int, error: AuthError?): FaceAuthError = fromCode(code) ?: fromAuthError(code, error)

    /** SDKResult.Error from registration: the code is text, numeric or e.g. ALREADY_REGISTERED. */
    fun fromRegistration(code: String?): FaceAuthError {
        if (code == "ALREADY_REGISTERED") return FaceAuthError.AlreadyRegistered()
        val number = code?.trim()?.toIntOrNull() ?: return FaceAuthError.Other(-1)
        return fromCode(number) ?: FaceAuthError.Other(number)
    }

    private fun fromCode(code: Int): FaceAuthError? = when (code) {
        410 -> FaceAuthError.RegistrationExpired()
        401, 909 -> FaceAuthError.NotRegistered(code)
        731, 973 -> FaceAuthError.Cancelled()
        915 -> FaceAuthError.CameraPermission()
        in 730..738, 778 -> FaceAuthError.CaptureFailed(code)
        // Rooted / modified / emulator / hooking: no retry helps on this phone.
        in 860..864, in 870..879, 912, 914 -> FaceAuthError.DeviceNotAllowed(code, retryable = false)
        // Settings, Play Services, memory or camera the user can change, then retry.
        880, 881, 890, 891, 892, 893, 901, 907, 911, 913 -> FaceAuthError.DeviceNotAllowed(code, retryable = true)
        in 902..906, 429 -> FaceAuthError.Network(code)
        200 -> FaceAuthError.Other(code) // nonce verification: server group, not integration
        in 100..260, 301, 400, 850, 9734, 9736, 9737 -> FaceAuthError.Integration(code)
        else -> null
    }

    private fun fromAuthError(code: Int, error: AuthError?): FaceAuthError = when (error) {
        AuthError.USER_CANCELLED -> FaceAuthError.Cancelled()
        AuthError.CAMERA_PERMISSION_DENIED -> FaceAuthError.CameraPermission()
        AuthError.LIVENESS_FAILED, AuthError.NO_FACE_DETECTED, AuthError.MULTIPLE_FACES_DETECTED,
        AuthError.POOR_IMAGE_QUALITY, AuthError.CAPTURE_TIMEOUT -> FaceAuthError.CaptureFailed(code)
        AuthError.NETWORK_ERROR -> FaceAuthError.Network(code)
        AuthError.MODEL_DOWNLOAD_FAILED, AuthError.OPENCV_DOWNLOAD_FAILED, AuthError.OPENCV_INIT_FAILED,
        AuthError.SDK_INITIALIZTATION_FAILED, AuthError.SDK_NOT_INITIALIZED -> FaceAuthError.SdkInitFailed(code)
        else -> FaceAuthError.Other(code)
    }
}
