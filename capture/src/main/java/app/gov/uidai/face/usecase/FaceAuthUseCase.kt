package app.gov.uidai.face.usecase

import app.gov.uidai.face.capture.FaceCaptureResult
import app.gov.uidai.face.model.FaceAuthResult
import app.gov.uidai.registration.data.remote.network.ApiResult

interface FaceAuthUseCase {

    /**
     * Capture result -> align -> embed -> PID -> TOKENUPGRADE. Pre-network failures come back as
     * ApiResult.Error with a FaceAuthException in errorData; gateway failures carry GatewayError.
     */
    suspend fun authenticate(uid: String, capture: FaceCaptureResult.Captured): ApiResult<FaceAuthResult>
}
