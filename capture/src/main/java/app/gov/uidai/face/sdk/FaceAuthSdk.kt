package app.gov.uidai.face.sdk

import android.app.Activity
import app.gov.uidai.face.model.FaceAuthError

/**
 * Our view of the UIDAI FaceAuth SDK (FaceAuthSDK). Implementations throw only [FaceAuthError];
 * nothing passed in or returned here (UID, payload, approval, PID) may be logged or stored.
 */
interface FaceAuthSdk {

    /** FaceAuthSDK.getState(). */
    fun state(): SdkState

    /** FaceAuthSDK.prefetchResources(): starts the model downloads early (Application.onCreate). */
    fun prefetch()

    /**
     * FaceAuthSDK.initiateDeviceRegistration(). Returns the RegistrationRequestPayload as JSON
     * ([RegistrationPayloadJson]) for the AUA to approve.
     */
    suspend fun initiateRegistration(): String

    /** FaceAuthSDK.completeDeviceRegistration() with the AUA-signed approval JSON, passed unchanged. */
    suspend fun completeRegistration(signedJson: String)

    /** FaceAuthSDK.clearRegistration(): forgets the device registration (error 410 recovery). */
    fun clearRegistration()

    /** FaceAuthSDK.init(). Returns once onReady has fired; cheap if already ready this session. */
    suspend fun init(onProgress: (String) -> Unit = {})

    /**
     * FaceAuthSDK.startAuthentication() in PID-only mode (skipFaceMatching = true, generatePid = true)
     * for [uid]. Returns the PID block exactly as the SDK delivered it.
     */
    suspend fun capturePid(activity: Activity, uid: String, txnId: String): PidBlock
}

/** FaceAuthSDK SDKState: NOT_REGISTERED, or READY (READY_FOR_FACE_AUTH). */
enum class SdkState { NOT_REGISTERED, READY }

/**
 * The SDK's PID block (PidResult) in both forms. Opaque: forwarded unchanged (any change breaks
 * its HMAC and signature), single use, never logged, cached or saved. [toString] hides it.
 */
data class PidBlock(val xml: String, val json: String) {
    override fun toString() = "PidBlock(<redacted>)"
}
