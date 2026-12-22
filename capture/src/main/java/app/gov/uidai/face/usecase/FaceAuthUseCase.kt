package app.gov.uidai.face.usecase

import android.app.Activity
import app.gov.uidai.face.model.FaceAuthResult
import app.gov.uidai.registration.data.remote.network.ApiResult

interface FaceAuthUseCase {

    /**
     * Resident face auth: validate [uid] -> device setup -> PID-only capture of [uid] (SDK screen
     * started from [activity]) -> PID auth. [onStep] reports progress for the UI. Failures come
     * back as ApiResult.Error with a FaceAuthError in errorData.
     */
    suspend fun authenticate(
        activity: Activity,
        uid: String,
        onStep: (FaceAuthStep) -> Unit = {}
    ): ApiResult<FaceAuthResult>
}

enum class FaceAuthStep { SETTING_UP_DEVICE, CAPTURING, AUTHENTICATING }
