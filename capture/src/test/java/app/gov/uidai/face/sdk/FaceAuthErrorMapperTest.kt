package app.gov.uidai.face.sdk

import app.gov.uidai.face.model.FaceAuthError
import com.uidai.faceauth.auths.AuthError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceAuthErrorMapperTest {

    @Test fun code410IsRegistrationExpired() {
        assertTrue(FaceAuthErrorMapper.fromAuth(410, AuthError.PROCESSING_ERROR) is FaceAuthError.RegistrationExpired)
        assertTrue(FaceAuthErrorMapper.fromRegistration("410") is FaceAuthError.RegistrationExpired)
    }

    @Test fun codesFollowTheDocGroups() {
        assertEquals("CANCELLED", FaceAuthErrorMapper.fromAuth(731, AuthError.USER_CANCELLED).code)
        assertEquals("CAMERA_PERMISSION", FaceAuthErrorMapper.fromAuth(915, AuthError.CAMERA_PERMISSION_DENIED).code)
        assertEquals("CAPTURE_736", FaceAuthErrorMapper.fromAuth(736, AuthError.LIVENESS_FAILED).code)
        assertEquals("NETWORK_429", FaceAuthErrorMapper.fromAuth(429, AuthError.NETWORK_ERROR).code)
        assertEquals("NOT_REGISTERED_909", FaceAuthErrorMapper.fromAuth(909, AuthError.SDK_NOT_INITIALIZED).code)
        assertEquals("INTEGRATION_9737", FaceAuthErrorMapper.fromRegistration("9737").code)
        assertEquals("SDK_ERROR_200", FaceAuthErrorMapper.fromRegistration("200").code)
        assertEquals("SDK_ERROR_9801", FaceAuthErrorMapper.fromAuth(9801, AuthError.PROCESSING_ERROR).code)
    }

    @Test fun rootedPhoneIsNotRetryableButUsbDebuggingIs() {
        assertFalse(FaceAuthErrorMapper.fromAuth(872, AuthError.SECURITY_CHECK_FAILED).retryable)
        assertTrue(FaceAuthErrorMapper.fromAuth(892, AuthError.SECURITY_CHECK_FAILED).retryable)
    }

    @Test fun unknownCodesFallBackToTheAuthError() {
        assertEquals("SDK_INIT_-5", FaceAuthErrorMapper.fromAuth(-5, AuthError.MODEL_DOWNLOAD_FAILED).code)
        assertEquals("CANCELLED", FaceAuthErrorMapper.fromAuth(-1, AuthError.USER_CANCELLED).code)
    }

    @Test fun registrationTextCodes() {
        assertTrue(FaceAuthErrorMapper.fromRegistration("ALREADY_REGISTERED") is FaceAuthError.AlreadyRegistered)
        assertEquals("SDK_ERROR_-1", FaceAuthErrorMapper.fromRegistration("something else").code)
        assertEquals("SDK_ERROR_-1", FaceAuthErrorMapper.fromRegistration(null).code)
    }
}
