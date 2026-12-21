package app.gov.uidai.face.sdk

import app.gov.uidai.face.model.FaceAuthError
import javax.inject.Inject

/**
 * Bound while the SDK artifact is unavailable: every call throws [FaceAuthError.SdkUnavailable].
 *
 * Gets replaced by UidaiFaceAuthSdk, the adapter over com.uidai.faceauth:face-auth-sdk:1.2.0,
 * once the artifact (GitHub Packages credentials) is available. The calls that adapter makes are
 * listed in docs/faceauth_sdk_integration_report.md.
 */
class UnavailableFaceAuthSdk @Inject constructor() : FaceAuthSdk {

    override suspend fun state(): SdkState = throw FaceAuthError.SdkUnavailable()

    override suspend fun initiateRegistration(): String = throw FaceAuthError.SdkUnavailable()

    override suspend fun completeRegistration(approval: String) = throw FaceAuthError.SdkUnavailable()

    override suspend fun init() = throw FaceAuthError.SdkUnavailable()

    override suspend fun capturePid(txnId: String): String = throw FaceAuthError.SdkUnavailable()
}
