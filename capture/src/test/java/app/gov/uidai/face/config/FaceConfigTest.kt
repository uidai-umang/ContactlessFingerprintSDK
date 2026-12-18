package app.gov.uidai.face.config

import app.gov.uidai.capture.BuildConfig
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceConfigTest {

    @Test
    fun stagingOtp_onlyInDebugAgainstStagingHost() {
        val staging = FaceConfig(staging = true).stagingOtp
        if (BuildConfig.DEBUG) assertTrue(staging?.matches(Regex("\\d{6}")) == true) else assertNull(staging)
    }

    @Test
    fun stagingOtp_neverForProduction() {
        assertNull(FaceConfig(staging = false).stagingOtp)
    }
}
