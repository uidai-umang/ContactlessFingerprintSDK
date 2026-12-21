package app.gov.uidai.face.usecase

import app.gov.uidai.registration.data.remote.network.ApiResult

interface DeviceSetupUseCase {

    /**
     * Registers the device with UIDAI if the SDK reports NOT_REGISTERED (initiate -> AUA approval ->
     * complete), then initialises the SDK. [forceRegistration] registers again regardless of state,
     * which is how the guide recovers from TOKEN_EXPIRED / PID_ENCRYPTION_FAILED.
     * Failures come back as ApiResult.Error with a FaceAuthError in errorData.
     */
    suspend fun ensureReady(forceRegistration: Boolean = false): ApiResult<Unit>
}
