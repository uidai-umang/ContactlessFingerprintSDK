package app.gov.uidai.face.usecase.impl

import app.gov.uidai.face.log.FaceAuthLog
import app.gov.uidai.face.model.FaceAuthError
import app.gov.uidai.face.model.faceAuthError
import app.gov.uidai.face.model.toApiError
import app.gov.uidai.face.repository.AuaApprovalRepository
import app.gov.uidai.face.sdk.FaceAuthSdk
import app.gov.uidai.face.sdk.SdkState
import app.gov.uidai.face.usecase.DeviceSetupUseCase
import app.gov.uidai.registration.data.remote.network.ApiResult
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

class DeviceSetupUseCaseImpl @Inject constructor(
    private val sdk: FaceAuthSdk,
    private val approvals: AuaApprovalRepository,
    private val log: FaceAuthLog
) : DeviceSetupUseCase {

    // One registration at a time: the SDK holds a single device identity.
    private val mutex = Mutex()

    override suspend fun ensureReady(forceRegistration: Boolean): ApiResult<Unit> = mutex.withLock {
        try {
            if (forceRegistration) {
                // initiate on a registered device fails with ALREADY_REGISTERED.
                sdk.clearRegistration()
                log.log(state = "REGISTRATION_CLEARED", code = null, txnId = null)
            }
            if (forceRegistration || step("state") { sdk.state() } == SdkState.NOT_REGISTERED) {
                log.log(state = "REGISTERING", code = null, txnId = null)
                // The payload and approval are opaque and only ever passed straight through.
                val payload = step("initiateRegistration") { sdk.initiateRegistration() }
                val approval = when (val result = approvals.approve(payload)) {
                    is ApiResult.Success -> result.data
                    is ApiResult.Error -> return@withLock fail(result.faceAuthError().apply { step = "approve" })
                }
                step("completeRegistration") { sdk.completeRegistration(approval) }
                log.log(state = "REGISTERED", code = null, txnId = null)
            }
            step("init") { sdk.init() }
            log.log(state = "READY", code = null, txnId = null)
            ApiResult.Success(Unit)
        } catch (e: FaceAuthError) {
            fail(e)
        }
    }

    /** Runs one setup step; a [FaceAuthError] from it leaves tagged with [name]. */
    private inline fun <T> step(name: String, block: () -> T): T = try {
        block()
    } catch (e: FaceAuthError) {
        e.step = name
        throw e
    }

    private fun fail(error: FaceAuthError): ApiResult.Error {
        log.log(state = "SETUP_FAILED", code = error.code, txnId = null)
        return error.toApiError()
    }
}
