package app.gov.uidai.face.usecase

import app.gov.uidai.face.log.FaceAuthLog
import app.gov.uidai.face.model.FaceAuthError
import app.gov.uidai.face.model.FaceAuthResult
import app.gov.uidai.face.repository.AuaApprovalRepository
import app.gov.uidai.face.repository.PidAuthRepository
import app.gov.uidai.face.sdk.FaceAuthSdk
import app.gov.uidai.face.sdk.SdkState
import app.gov.uidai.registration.data.remote.network.ApiResult

/** Records every call in order. [captures] supplies capturePid outcomes, one per call. */
class FakeFaceAuthSdk(
    var sdkState: SdkState = SdkState.REGISTERED,
    private val payload: String = "registration-payload",
    captures: List<Result<String>> = listOf(Result.success("pid"))
) : FaceAuthSdk {
    val calls = mutableListOf<String>()
    val captureTxnIds = mutableListOf<String>()
    var completedApproval: String? = null
    private val captures = ArrayDeque(captures)

    override suspend fun state(): SdkState {
        calls += "state"
        return sdkState
    }

    override suspend fun initiateRegistration(): String {
        calls += "initiate"
        return payload
    }

    override suspend fun completeRegistration(approval: String) {
        calls += "complete"
        completedApproval = approval
        sdkState = SdkState.REGISTERED
    }

    override suspend fun init() {
        calls += "init"
    }

    override suspend fun capturePid(txnId: String): String {
        calls += "capture"
        captureTxnIds += txnId
        return captures.removeFirst().getOrThrow()
    }
}

class FakeAuaApprovalRepository(
    private val result: ApiResult<String> = ApiResult.Success("signed-approval")
) : AuaApprovalRepository {
    val payloads = mutableListOf<String>()

    override suspend fun approve(payload: String): ApiResult<String> {
        payloads += payload
        return result
    }
}

class FakePidAuthRepository(
    private val result: ApiResult<FaceAuthResult> = ApiResult.Success(FaceAuthResult("ref-1"))
) : PidAuthRepository {
    data class Call(val uid: String, val pid: String, val txnId: String)

    val calls = mutableListOf<Call>()

    override suspend fun authenticate(uid: String, pid: String, txnId: String): ApiResult<FaceAuthResult> {
        calls += Call(uid, pid, txnId)
        return result
    }
}

/** Collects log lines so tests can check what would reach logcat. */
class RecordingFaceAuthLog : FaceAuthLog {
    val lines = mutableListOf<String>()

    override fun log(state: String, code: String?, txnId: String?) {
        lines += "state=$state code=$code txnId=$txnId"
    }
}

fun ApiResult<*>.errorCode(): String? = ((this as? ApiResult.Error)?.errorData as? FaceAuthError)?.code
