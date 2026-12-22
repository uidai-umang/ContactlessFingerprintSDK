package app.gov.uidai.face.usecase

import android.app.Activity
import app.gov.uidai.face.log.FaceAuthLog
import app.gov.uidai.face.model.FaceAuthError
import app.gov.uidai.face.model.FaceAuthResult
import app.gov.uidai.face.repository.AuaApprovalRepository
import app.gov.uidai.face.repository.PidAuthRepository
import app.gov.uidai.face.sdk.FaceAuthSdk
import app.gov.uidai.face.sdk.PidBlock
import app.gov.uidai.face.sdk.SdkState
import app.gov.uidai.registration.data.remote.network.ApiResult

fun pid(tag: String = "pid") = PidBlock(xml = "<Pid>$tag</Pid>", json = "{\"pid\":\"$tag\"}")

/** The use cases only pass the Activity through; never touched in these tests. */
val testActivity = Activity()

/**
 * Records every call in order. [captures] supplies capturePid outcomes, one per call.
 * [failures] makes a call (by its name in [calls]) throw the given error.
 */
class FakeFaceAuthSdk(
    var sdkState: SdkState = SdkState.READY,
    private val payload: String = "registration-payload",
    captures: List<Result<PidBlock>> = listOf(Result.success(pid())),
    private val failures: Map<String, FaceAuthError> = emptyMap()
) : FaceAuthSdk {
    val calls = mutableListOf<String>()
    val captureTxnIds = mutableListOf<String>()
    val captureUids = mutableListOf<String>()
    val captureActivities = mutableListOf<Activity>()
    var completedApproval: String? = null
    private val captures = ArrayDeque(captures)

    override fun state(): SdkState {
        calls += "state"
        failures["state"]?.let { throw it }
        return sdkState
    }

    override fun prefetch() {
        calls += "prefetch"
    }

    override suspend fun initiateRegistration(): String {
        calls += "initiate"
        failures["initiate"]?.let { throw it }
        return payload
    }

    override suspend fun completeRegistration(signedJson: String) {
        calls += "complete"
        failures["complete"]?.let { throw it }
        completedApproval = signedJson
        sdkState = SdkState.READY
    }

    override fun clearRegistration() {
        calls += "clear"
        sdkState = SdkState.NOT_REGISTERED
    }

    override suspend fun init(onProgress: (String) -> Unit) {
        calls += "init"
        failures["init"]?.let { throw it }
    }

    override suspend fun capturePid(activity: Activity, uid: String, txnId: String): PidBlock {
        calls += "capture"
        captureActivities += activity
        captureUids += uid
        captureTxnIds += txnId
        return captures.removeFirst().getOrThrow()
    }
}

class FakeAuaApprovalRepository(
    private val result: ApiResult<String> = ApiResult.Success("signed-approval")
) : AuaApprovalRepository {
    val payloads = mutableListOf<String>()

    override suspend fun approve(payloadJson: String): ApiResult<String> {
        payloads += payloadJson
        return result
    }
}

class FakePidAuthRepository(
    private val result: ApiResult<FaceAuthResult> = ApiResult.Success(FaceAuthResult("ref-1"))
) : PidAuthRepository {
    data class Call(val uid: String, val pid: PidBlock, val txnId: String)

    val calls = mutableListOf<Call>()

    override suspend fun authenticate(uid: String, pid: PidBlock, txnId: String): ApiResult<FaceAuthResult> {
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
