package app.gov.uidai.face.di

import app.gov.uidai.face.repository.impl.DebugFakePidAuthRepository
import app.gov.uidai.face.sdk.PidBlock
import app.gov.uidai.registration.data.remote.network.ApiResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs in testDebugUnitTest only. */
class PidAuthBindingDebugTest {

    @Test fun debugBindsTheFakePidRepository() {
        val bound = PidAuthBindingModule.providePidAuthRepository(DebugFakePidAuthRepository())
        assertTrue(bound is DebugFakePidAuthRepository)
    }

    @Test fun fakeReturnsDebugReferenceFromTxnId() = runBlocking {
        val result = DebugFakePidAuthRepository().authenticate(
            uid = "234567890123",
            pid = PidBlock(xml = "<Pid/>", json = "{}"),
            txnId = "txn-1"
        )
        assertEquals("DEBUG-REF-txn-1", (result as ApiResult.Success).data.referenceId)
    }
}
