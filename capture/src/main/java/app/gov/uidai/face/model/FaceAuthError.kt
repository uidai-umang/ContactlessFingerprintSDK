package app.gov.uidai.face.model

import app.gov.uidai.registration.data.remote.network.ApiResult

/**
 * Typed face-auth failures. The SDK cases follow the groups in UIDAI's error-code doc
 * (docs/4-error-codes.md of the SDK sample); see FaceAuthErrorMapper. [code] is safe to log.
 * Messages never carry the UID, PID, payload, approval, signature or key.
 */
sealed class FaceAuthError(val code: String, message: String, val retryable: Boolean) : Exception(message) {

    /**
     * The DeviceSetupUseCase step that failed (state, initiateRegistration, approve,
     * completeRegistration, init), or null. Diagnostic: the UI shows it in debug builds only.
     */
    var step: String? = null
        internal set

    // FaceAuth SDK
    /** 410: the device certificate (365 days) expired. Recovered by clearRegistration() + registering again. */
    class RegistrationExpired : FaceAuthError("REGISTRATION_EXPIRED", "Device registration expired", retryable = true)
    /** 401 / 909: SDK used before the device was registered. */
    class NotRegistered(val sdkCode: Int) : FaceAuthError("NOT_REGISTERED_$sdkCode", "Device not registered", retryable = true)
    /** 731 / 973 / onCancelled: the user left the capture screen. */
    class Cancelled : FaceAuthError("CANCELLED", "Capture cancelled", retryable = true)
    /** 915: camera permission denied. */
    class CameraPermission : FaceAuthError("CAMERA_PERMISSION", "Camera permission not granted", retryable = true)
    /** 7xx: capture failed for a reason the user can fix (light, blur, blink, timeout...). */
    class CaptureFailed(val sdkCode: Int) : FaceAuthError("CAPTURE_$sdkCode", "Face capture failed", retryable = true)
    /** 860-893, 901, 907, 911-914: the phone is not allowed (rooted, debugging on, emulator, low memory...). */
    class DeviceNotAllowed(val sdkCode: Int, retryable: Boolean) :
        FaceAuthError("DEVICE_$sdkCode", "Device not allowed by the FaceAuth SDK", retryable)
    /** 902-906, 429: network or server availability. */
    class Network(val sdkCode: Int) : FaceAuthError("NETWORK_$sdkCode", "FaceAuth network error", retryable = true)
    /** init() did not finish (model / OpenCV download or load). */
    class SdkInitFailed(val sdkCode: Int) : FaceAuthError("SDK_INIT_$sdkCode", "FaceAuth SDK init failed", retryable = true)
    /** 100-260, 301, 400, 850, 9734, 9736, 9737 and similar: our integration or UIDAI onboarding is wrong. */
    class Integration(val sdkCode: Int) : FaceAuthError("INTEGRATION_$sdkCode", "FaceAuth integration error $sdkCode", retryable = false)
    /** ALREADY_REGISTERED from registration. */
    class AlreadyRegistered : FaceAuthError("ALREADY_REGISTERED", "Device already registered", retryable = true)
    /** Server / internal SDK errors (96xx-99xx, 500, 999...); [sdkCode] is -1 when the SDK gave no number. */
    class Other(val sdkCode: Int) : FaceAuthError("SDK_ERROR_$sdkCode", "FaceAuth SDK error $sdkCode", retryable = true)

    // AUA approval (LocalAuaApprovalRepository)
    class AuaKeyNotConfigured : FaceAuthError("AUA_KEY_NOT_CONFIGURED", "AUA signing key not configured", retryable = false)
    /** The device signature on the registration payload did not verify, so nothing was signed. */
    class DeviceSignatureInvalid : FaceAuthError("DEVICE_SIGNATURE_INVALID", "Device signature check failed", retryable = true)
    /** Malformed payload or unusable AUA key. */
    class ApprovalSigningFailed : FaceAuthError("APPROVAL_SIGNING_FAILED", "AUA approval signing failed", retryable = false)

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
