package app.gov.uidai.face.usecase

import app.gov.uidai.face.model.FaceAuthError
import app.gov.uidai.face.model.FaceAuthResult
import app.gov.uidai.face.sdk.SdkState
import app.gov.uidai.face.usecase.impl.DeviceSetupUseCaseImpl
import app.gov.uidai.face.usecase.impl.FaceAuthUseCaseImpl
import app.gov.uidai.registration.data.remote.network.ApiResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceAuthUseCaseImplTest {

    private val uid = "234567890123"
    private val log = RecordingFaceAuthLog()

    private fun useCase(
        sdk: FakeFaceAuthSdk,
        pidAuth: FakePidAuthRepository = FakePidAuthRepository(),
        approvals: FakeAuaApprovalRepository = FakeAuaApprovalRepository()
    ) = FaceAuthUseCaseImpl(sdk, DeviceSetupUseCaseImpl(sdk, approvals, log), pidAuth, log)

    @Test fun invalidUidIsRejectedBeforeTheSdk() = runBlocking {
        for (bad in listOf("", "12345678901", "1234567890123", "12345678901a", "1234 5678 9012")) {
            val sdk = FakeFaceAuthSdk()
            val pidAuth = FakePidAuthRepository()

            val result = useCase(sdk, pidAuth).authenticate(bad)

            assertEquals(bad, "INVALID_UID", result.errorCode())
            assertTrue(bad, sdk.calls.isEmpty())
            assertTrue(bad, pidAuth.calls.isEmpty())
        }
    }

    @Test fun notRegisteredRunsDeviceSetupBeforeCapture() = runBlocking {
        val sdk = FakeFaceAuthSdk(sdkState = SdkState.NOT_REGISTERED)
        val steps = mutableListOf<FaceAuthStep>()

        val result = useCase(sdk).authenticate(uid) { steps += it }

        assertEquals(ApiResult.Success(FaceAuthResult("ref-1")), result)
        assertEquals(listOf("state", "initiate", "complete", "init", "capture"), sdk.calls)
        assertEquals(
            listOf(FaceAuthStep.SETTING_UP_DEVICE, FaceAuthStep.CAPTURING, FaceAuthStep.AUTHENTICATING),
            steps
        )
    }

    @Test fun tokenExpiredReSetsUpOnceAndRetriesOnce() = runBlocking {
        val sdk = FakeFaceAuthSdk(
            captures = listOf(Result.failure(FaceAuthError.TokenExpired()), Result.success("pid-2"))
        )
        val pidAuth = FakePidAuthRepository()

        val result = useCase(sdk, pidAuth).authenticate(uid)

        assertTrue(result is ApiResult.Success)
        assertEquals(
            listOf("state", "init", "capture", "initiate", "complete", "init", "capture"),
            sdk.calls
        )
        assertEquals(1, pidAuth.calls.size)
        assertEquals("pid-2", pidAuth.calls.single().pid)
        // A retry is a new transaction.
        assertNotEquals(sdk.captureTxnIds[0], sdk.captureTxnIds[1])
    }

    @Test fun pidEncryptionFailedAlsoReSetsUpAndRetries() = runBlocking {
        val sdk = FakeFaceAuthSdk(
            captures = listOf(Result.failure(FaceAuthError.PidEncryptionFailed()), Result.success("pid"))
        )

        val result = useCase(sdk).authenticate(uid)

        assertTrue(result is ApiResult.Success)
        assertEquals(1, sdk.calls.count { it == "initiate" })
        assertEquals(2, sdk.calls.count { it == "capture" })
    }

    @Test fun tokenExpiredTwiceGivesUpAfterOneRetry() = runBlocking {
        val sdk = FakeFaceAuthSdk(
            captures = listOf(
                Result.failure(FaceAuthError.TokenExpired()),
                Result.failure(FaceAuthError.TokenExpired()),
                Result.success("never-reached")
            )
        )
        val pidAuth = FakePidAuthRepository()

        val result = useCase(sdk, pidAuth).authenticate(uid)

        assertEquals("TOKEN_EXPIRED", result.errorCode())
        assertEquals(1, sdk.calls.count { it == "initiate" })
        assertEquals(2, sdk.calls.count { it == "capture" })
        assertTrue(pidAuth.calls.isEmpty())
    }

    @Test fun otherCaptureErrorsAreNotRetried() = runBlocking {
        val sdk = FakeFaceAuthSdk(captures = listOf(Result.failure(FaceAuthError.LivenessFailed())))

        val result = useCase(sdk).authenticate(uid)

        assertEquals("LIVENESS_FAILED", result.errorCode())
        assertEquals(listOf("state", "init", "capture"), sdk.calls)
    }

    @Test fun pidIsPassedThroughUnchanged() = runBlocking {
        // Whitespace, newlines and unicode must survive: any change breaks the PID's HMAC.
        val pid = "{\"sKey\": {\"ci\":\"20260101\"},\n  \"data\":\"QUJD+/=\" }\r\né "
        val sdk = FakeFaceAuthSdk(captures = listOf(Result.success(pid)))
        val pidAuth = FakePidAuthRepository()

        useCase(sdk, pidAuth).authenticate(uid)

        val call = pidAuth.calls.single()
        assertSame(pid, call.pid)
        assertEquals(uid, call.uid)
        assertEquals(sdk.captureTxnIds.single(), call.txnId)
    }

    @Test fun pidAuthBackendErrorIsTyped() = runBlocking {
        val sdk = FakeFaceAuthSdk()
        val pidAuth = FakePidAuthRepository(ApiResult.Error(message = "bad gateway", code = 502))

        val result = useCase(sdk, pidAuth).authenticate(uid)

        assertEquals("BACKEND_502", result.errorCode())
    }

    @Test fun logsCarryOnlyStateCodeAndTxnId() = runBlocking {
        val pid = "PID-SECRET-BLOB"
        val sdk = FakeFaceAuthSdk(
            captures = listOf(Result.failure(FaceAuthError.TokenExpired()), Result.success(pid))
        )

        useCase(sdk).authenticate(uid)

        assertTrue(log.lines.isNotEmpty())
        assertTrue(log.lines.none { uid in it || pid in it || "approval" in it || "payload" in it })
    }
}
