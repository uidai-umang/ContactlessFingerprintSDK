package app.gov.uidai.face.model

import app.gov.uidai.registration.data.remote.network.ApiResult

/**
 * Typed face-auth failures. The SDK cases mirror the FaceAuth SDK's AuthError list.
 * [code] is safe to log. Messages never carry the UID, PID, image, tokens or approval.
 */
sealed class FaceAuthError(val code: String, message: String, val retryable: Boolean) : Exception(message) {

    // FaceAuth SDK AuthError
    class LivenessFailed : FaceAuthError("LIVENESS_FAILED", "Liveness check failed", retryable = true)
    class CameraPermission : FaceAuthError("CAMERA_PERMISSION", "Camera permission not granted", retryable = true)
    class SdkNotInitialised : FaceAuthError("SDK_NOT_INITIALISED", "SDK used before init completed", retryable = true)
    class TokenExpired : FaceAuthError("TOKEN_EXPIRED", "Device registration token expired", retryable = true)
    class AttestationFailed : FaceAuthError("ATTESTATION_FAILED", "Device failed hardware attestation", retryable = false)
    class DeviceNotSupported : FaceAuthError("DEVICE_NOT_SUPPORTED", "Device not supported by the SDK", retryable = false)
    class PidEncryptionFailed : FaceAuthError("PID_ENCRYPTION_FAILED", "PID encryption certificate missing or expired", retryable = true)
    class CameraError : FaceAuthError("CAMERA_ERROR", "Camera hardware error", retryable = true)
    class Cancelled : FaceAuthError("CANCELLED", "Capture cancelled", retryable = true)
    /** Any other SDK failure; [sdkCode] is the SDK's integer error code (guide Appendix A). */
    class Other(val sdkCode: Int) : FaceAuthError("SDK_ERROR_$sdkCode", "FaceAuth SDK error $sdkCode", retryable = true)
    /** The SDK artifact is not integrated yet (UnavailableFaceAuthSdk). */
    class SdkUnavailable : FaceAuthError("SDK_UNAVAILABLE", "FaceAuth SDK not available in this build", retryable = false)

    // Host app
    class InvalidUid : FaceAuthError("INVALID_UID", "Aadhaar number must be 12 digits", retryable = true)
    class ApprovalApiNotConfigured : FaceAuthError("APPROVAL_API_NOT_CONFIGURED", "AUA approval API not configured", retryable = false)
    class PidAuthApiNotConfigured : FaceAuthError("PID_AUTH_API_NOT_CONFIGURED", "PID auth API not configured", retryable = false)
    /** A backend call failed; [httpCode] is null for network failures. */
    class Backend(val httpCode: Int?) :
        FaceAuthError("BACKEND_${httpCode ?: "NETWORK"}", "Backend call failed", retryable = true)
}

fun FaceAuthError.toApiError(): ApiResult.Error = ApiResult.Error(message = message.orEmpty(), errorData = this)

/** The typed error behind [ApiResult.Error]; untyped backend errors become [FaceAuthError.Backend]. */
fun ApiResult.Error.faceAuthError(): FaceAuthError = errorData as? FaceAuthError ?: FaceAuthError.Backend(code)
