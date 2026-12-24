package app.gov.uidai.face.di

import app.gov.uidai.face.model.faceAuthError
import app.gov.uidai.face.repository.impl.NotConfiguredPidAuthRepository
import app.gov.uidai.face.sdk.PidBlock
import app.gov.uidai.registration.data.remote.network.ApiResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Runs in testReleaseUnitTest only. */
class PidAuthBindingReleaseTest {

    @Test fun releaseBindsNotConfigured() = runBlocking {
        val bound = PidAuthBindingModule.providePidAuthRepository(NotConfiguredPidAuthRepository())
        assertTrue(bound is NotConfiguredPidAuthRepository)
        val result = bound.authenticate("234567890123", PidBlock(xml = "<Pid/>", json = "{}"), "txn-1")
        assertEquals("PID_AUTH_API_NOT_CONFIGURED", (result as ApiResult.Error).faceAuthError().code)
    }

    @Test fun debugFakeIsNotOnTheReleaseClasspath() {
        try {
            Class.forName("app.gov.uidai.face.repository.impl.DebugFakePidAuthRepository")
            fail("DebugFakePidAuthRepository must not be compiled into release")
        } catch (_: ClassNotFoundException) {
            // expected
        }
    }
}
