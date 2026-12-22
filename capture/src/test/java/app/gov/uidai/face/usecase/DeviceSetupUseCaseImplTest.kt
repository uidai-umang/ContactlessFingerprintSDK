package app.gov.uidai.face.usecase

import app.gov.uidai.face.sdk.SdkState
import app.gov.uidai.face.usecase.impl.DeviceSetupUseCaseImpl
import app.gov.uidai.registration.data.remote.network.ApiResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSetupUseCaseImplTest {

    private val log = RecordingFaceAuthLog()

    @Test fun registeredDeviceSkipsRegistrationAndOnlyInits() = runBlocking {
        val sdk = FakeFaceAuthSdk(sdkState = SdkState.READY)
        val approvals = FakeAuaApprovalRepository()

        val result = DeviceSetupUseCaseImpl(sdk, approvals, log).ensureReady()

        assertTrue(result is ApiResult.Success)
        assertEquals(listOf("state", "init"), sdk.calls)
        assertTrue(approvals.payloads.isEmpty())
    }

    @Test fun unregisteredDeviceRegistersThroughAuaThenInits() = runBlocking {
        val sdk = FakeFaceAuthSdk(sdkState = SdkState.NOT_REGISTERED, payload = "payload-xyz")
        val approvals = FakeAuaApprovalRepository(ApiResult.Success("approval-xyz"))

        val result = DeviceSetupUseCaseImpl(sdk, approvals, log).ensureReady()

        assertTrue(result is ApiResult.Success)
        assertEquals(listOf("state", "initiate", "complete", "init"), sdk.calls)
        assertEquals(listOf("payload-xyz"), approvals.payloads)
        assertEquals("approval-xyz", sdk.completedApproval)
    }

    @Test fun approvalFailureStopsBeforeCompleteAndInit() = runBlocking {
        val sdk = FakeFaceAuthSdk(sdkState = SdkState.NOT_REGISTERED)
        val approvals = FakeAuaApprovalRepository(ApiResult.Error(message = "down", code = 503))

        val result = DeviceSetupUseCaseImpl(sdk, approvals, log).ensureReady()

        assertEquals("BACKEND_503", result.errorCode())
        assertEquals(listOf("state", "initiate"), sdk.calls)
    }

    @Test fun forcedRegistrationClearsThenRegistersEvenWhenRegistered() = runBlocking {
        val sdk = FakeFaceAuthSdk(sdkState = SdkState.READY)

        DeviceSetupUseCaseImpl(sdk, FakeAuaApprovalRepository(), log).ensureReady(forceRegistration = true)

        assertEquals(listOf("clear", "initiate", "complete", "init"), sdk.calls)
    }

    @Test fun logsNeverContainPayloadOrApproval() = runBlocking {
        val sdk = FakeFaceAuthSdk(sdkState = SdkState.NOT_REGISTERED, payload = "payload-secret")

        DeviceSetupUseCaseImpl(sdk, FakeAuaApprovalRepository(ApiResult.Success("approval-secret")), log)
            .ensureReady()

        assertTrue(log.lines.none { "secret" in it })
    }
}
