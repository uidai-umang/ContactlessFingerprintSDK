package app.gov.uidai.face.sdk

import app.gov.uidai.face.model.FaceAuthError

/**
 * Our view of the UIDAI FaceAuth SDK (FaceAuthSDK), as suspend functions.
 * Implementations throw only [FaceAuthError]; nothing returned here may be logged or stored.
 */
interface FaceAuthSdk {

    /** FaceAuthSDK.getState(). */
    suspend fun state(): SdkState

    /** FaceAuthSDK.initiateDeviceRegistration(). Returns the registration payload for the AUA, opaque to us. */
    suspend fun initiateRegistration(): String

    /** FaceAuthSDK.completeDeviceRegistration() with the AUA-signed [approval], passed unchanged. */
    suspend fun completeRegistration(approval: String)

    /** FaceAuthSDK.init(). Returns once onReady has fired; cheap if already ready this session. */
    suspend fun init()

    /**
     * FaceAuthSDK.startAuthentication() in PID-only mode (skipFaceMatching = true, generatePid = true).
     * Returns the encrypted PID block exactly as the SDK delivered it.
     */
    suspend fun capturePid(txnId: String): String
}

/**
 * The guide only branches on NOT_REGISTERED (register first) versus anything else (go straight
 * to init), so every other SDK state maps to [REGISTERED].
 */
enum class SdkState { NOT_REGISTERED, REGISTERED }
