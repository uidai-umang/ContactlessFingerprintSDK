package app.gov.uidai.face.usecase

import app.gov.uidai.registration.data.remote.network.ApiResult

interface DeviceSetupUseCase {

    /**
     * Registers the device with UIDAI if the SDK reports NOT_REGISTERED (initiate -> AUA approval ->
     * complete), then initialises the SDK. [forceRegistration] clears the current registration and
     * registers again, which is how UIDAI's docs recover from error 410 (registration expired).
     * Failures come back as ApiResult.Error with a FaceAuthError in errorData.
     */
    suspend fun ensureReady(forceRegistration: Boolean = false): ApiResult<Unit>
}
