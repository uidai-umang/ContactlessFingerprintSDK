package app.gov.uidai.face.usecase

import app.gov.uidai.face.model.FaceAuthError
import app.gov.uidai.face.model.FaceAuthResult
import app.gov.uidai.face.sdk.PidBlock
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

            val result = useCase(sdk, pidAuth).authenticate(testActivity, bad)

            assertEquals(bad, "INVALID_UID", result.errorCode())
            assertTrue(bad, sdk.calls.isEmpty())
            assertTrue(bad, pidAuth.calls.isEmpty())
        }
    }

    @Test fun notRegisteredRunsDeviceSetupBeforeCapture() = runBlocking {
        val sdk = FakeFaceAuthSdk(sdkState = SdkState.NOT_REGISTERED)
        val steps = mutableListOf<FaceAuthStep>()

        val result = useCase(sdk).authenticate(testActivity, uid) { steps += it }

        assertEquals(ApiResult.Success(FaceAuthResult("ref-1")), result)
        assertEquals(listOf("state", "initiate", "complete", "init", "capture"), sdk.calls)
        assertEquals(
            listOf(FaceAuthStep.SETTING_UP_DEVICE, FaceAuthStep.CAPTURING, FaceAuthStep.AUTHENTICATING),
            steps
        )
    }

    @Test fun uidAndActivityArePassedToTheSdk() = runBlocking {
        val sdk = FakeFaceAuthSdk()

        useCase(sdk).authenticate(testActivity, uid)

        assertEquals(listOf(uid), sdk.captureUids)
        assertSame(testActivity, sdk.captureActivities.single())
    }

    @Test fun registrationExpiredClearsReRegistersOnceAndRetriesOnce() = runBlocking {
        val sdk = FakeFaceAuthSdk(
            captures = listOf(Result.failure(FaceAuthError.RegistrationExpired()), Result.success(pid("pid-2")))
        )
        val pidAuth = FakePidAuthRepository()

        val result = useCase(sdk, pidAuth).authenticate(testActivity, uid)

        assertTrue(result is ApiResult.Success)
        assertEquals(
            listOf("state", "init", "capture", "clear", "initiate", "complete", "init", "capture"),
            sdk.calls
        )
        assertEquals(1, pidAuth.calls.size)
        assertEquals(pid("pid-2"), pidAuth.calls.single().pid)
        // A retry is a new transaction.
        assertNotEquals(sdk.captureTxnIds[0], sdk.captureTxnIds[1])
    }

    @Test fun registrationExpiredTwiceGivesUpAfterOneRetry() = runBlocking {
        val sdk = FakeFaceAuthSdk(
            captures = listOf(
                Result.failure(FaceAuthError.RegistrationExpired()),
                Result.failure(FaceAuthError.RegistrationExpired()),
                Result.success(pid("never-reached"))
            )
        )
        val pidAuth = FakePidAuthRepository()

        val result = useCase(sdk, pidAuth).authenticate(testActivity, uid)

        assertEquals("REGISTRATION_EXPIRED", result.errorCode())
        assertEquals(1, sdk.calls.count { it == "clear" })
        assertEquals(1, sdk.calls.count { it == "initiate" })
        assertEquals(2, sdk.calls.count { it == "capture" })
        assertTrue(pidAuth.calls.isEmpty())
    }

    @Test fun reRegistrationFailureIsReturnedWithoutRetry() = runBlocking {
        val sdk = FakeFaceAuthSdk(captures = listOf(Result.failure(FaceAuthError.RegistrationExpired())))
        val approvals = FakeAuaApprovalRepository(FaceAuthError.AuaKeyNotConfigured().let {
            ApiResult.Error(message = "", errorData = it)
        })

        val result = useCase(sdk, approvals = approvals).authenticate(testActivity, uid)

        assertEquals("AUA_KEY_NOT_CONFIGURED", result.errorCode())
        assertEquals(1, sdk.calls.count { it == "capture" })
    }

    @Test fun otherCaptureErrorsAreNotRetried() = runBlocking {
        val sdk = FakeFaceAuthSdk(captures = listOf(Result.failure(FaceAuthError.CaptureFailed(730))))

        val result = useCase(sdk).authenticate(testActivity, uid)

        assertEquals("CAPTURE_730", result.errorCode())
        assertEquals(listOf("state", "init", "capture"), sdk.calls)
    }

    @Test fun pidIsPassedThroughUnchanged() = runBlocking {
        // Whitespace, newlines and unicode must survive: any change breaks the PID's HMAC.
        val pid = PidBlock(
            xml = "<PidData>\n  <Skey ci=\"20260101\">QUJD+/=</Skey>\r\n</PidData>é ",
            json = "{\"sKey\": {\"ci\":\"20260101\"},\n  \"data\":\"QUJD+/=\" }\r\né "
        )
        val sdk = FakeFaceAuthSdk(captures = listOf(Result.success(pid)))
        val pidAuth = FakePidAuthRepository()

        useCase(sdk, pidAuth).authenticate(testActivity, uid)

        val call = pidAuth.calls.single()
        assertSame(pid, call.pid)
        assertEquals(uid, call.uid)
        assertEquals(sdk.captureTxnIds.single(), call.txnId)
    }

    @Test fun pidAuthBackendErrorIsTyped() = runBlocking {
        val sdk = FakeFaceAuthSdk()
        val pidAuth = FakePidAuthRepository(ApiResult.Error(message = "bad gateway", code = 502))

        val result = useCase(sdk, pidAuth).authenticate(testActivity, uid)

        assertEquals("BACKEND_502", result.errorCode())
    }

    @Test fun logsCarryOnlyStateCodeAndTxnId() = runBlocking {
        val pid = pid("PID-SECRET-BLOB")
        val sdk = FakeFaceAuthSdk(
            captures = listOf(Result.failure(FaceAuthError.RegistrationExpired()), Result.success(pid))
        )

        useCase(sdk).authenticate(testActivity, uid)

        assertTrue(log.lines.isNotEmpty())
        assertTrue(log.lines.none { uid in it || "PID-SECRET" in it || "approval" in it || "payload" in it })
    }

    @Test fun pidBlockToStringHidesThePid() {
        val text = pid("PID-SECRET").toString()

        assertTrue("PID-SECRET" !in text)
    }
}
