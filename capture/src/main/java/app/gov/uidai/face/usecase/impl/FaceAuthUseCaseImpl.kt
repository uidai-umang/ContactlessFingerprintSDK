package app.gov.uidai.face.usecase.impl

import app.gov.uidai.face.log.FaceAuthLog
import app.gov.uidai.face.model.FaceAuthError
import app.gov.uidai.face.model.FaceAuthResult
import app.gov.uidai.face.model.faceAuthError
import app.gov.uidai.face.model.toApiError
import app.gov.uidai.face.repository.PidAuthRepository
import app.gov.uidai.face.sdk.FaceAuthSdk
import app.gov.uidai.face.usecase.DeviceSetupUseCase
import app.gov.uidai.face.usecase.FaceAuthStep
import app.gov.uidai.face.usecase.FaceAuthUseCase
import app.gov.uidai.registration.data.remote.network.ApiResult
import java.util.UUID
import javax.inject.Inject

class FaceAuthUseCaseImpl @Inject constructor(
    private val sdk: FaceAuthSdk,
    private val deviceSetup: DeviceSetupUseCase,
    private val pidAuth: PidAuthRepository,
    private val log: FaceAuthLog
) : FaceAuthUseCase {

    override suspend fun authenticate(uid: String, onStep: (FaceAuthStep) -> Unit): ApiResult<FaceAuthResult> {
        if (!UID_PATTERN.matches(uid)) {
            log.log(state = "REJECTED", code = FaceAuthError.InvalidUid().code, txnId = null)
            return FaceAuthError.InvalidUid().toApiError()
        }

        onStep(FaceAuthStep.SETTING_UP_DEVICE)
        (deviceSetup.ensureReady() as? ApiResult.Error)?.let { return it }

        val first = captureAndAuthenticate(uid, onStep)
        if (first !is ApiResult.Error || !first.faceAuthError().needsReSetup()) return first

        // Guide: TOKEN_EXPIRED / PID_ENCRYPTION_FAILED -> register again, re-init. Once, then one retry.
        onStep(FaceAuthStep.SETTING_UP_DEVICE)
        (deviceSetup.ensureReady(forceRegistration = true) as? ApiResult.Error)?.let { return it }
        return captureAndAuthenticate(uid, onStep)
    }

    private suspend fun captureAndAuthenticate(
        uid: String,
        onStep: (FaceAuthStep) -> Unit
    ): ApiResult<FaceAuthResult> {
        // Fresh per capture: the SDK rejects a reused txnId.
        val txnId = UUID.randomUUID().toString()

        onStep(FaceAuthStep.CAPTURING)
        log.log(state = "CAPTURING", code = null, txnId = txnId)
        val pid = try {
            sdk.capturePid(txnId)
        } catch (e: FaceAuthError) {
            log.log(state = "CAPTURE_FAILED", code = e.code, txnId = txnId)
            return e.toApiError()
        }

        onStep(FaceAuthStep.AUTHENTICATING)
        log.log(state = "AUTHENTICATING", code = null, txnId = txnId)
        // PID forwarded exactly as the SDK returned it.
        return when (val result = pidAuth.authenticate(uid, pid, txnId)) {
            is ApiResult.Success -> {
                log.log(state = "SUCCESS", code = null, txnId = txnId)
                result
            }
            is ApiResult.Error -> {
                val error = result.faceAuthError()
                log.log(state = "AUTH_FAILED", code = error.code, txnId = txnId)
                error.toApiError()
            }
        }
    }

    private fun FaceAuthError.needsReSetup(): Boolean =
        this is FaceAuthError.TokenExpired || this is FaceAuthError.PidEncryptionFailed

    private companion object {
        val UID_PATTERN = Regex("\\d{12}")
    }
}
