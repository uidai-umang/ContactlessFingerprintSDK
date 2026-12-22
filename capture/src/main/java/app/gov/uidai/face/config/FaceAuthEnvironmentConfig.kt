package app.gov.uidai.face.config

import app.gov.uidai.capture.BuildConfig
import com.uidai.faceauth.helper.Environment

/**
 * FaceAuth SDK environment and AUA credentials for this build, and the only reader of the
 * FACE_AUA_* BuildConfig fields (from local.properties, never hardcoded):
 * debug -> [Environment.STAGING] + the _STAGING values, release -> [Environment.PROD] + the _PROD values.
 * A new AUA code or key is a local.properties edit.
 *
 * [auaPrivateKey] is the Base64 PKCS#8 AUA signing key, in the app only temporarily (see
 * LocalAuaApprovalRepository). Never log it; [toString] leaves it out.
 */
class FaceAuthEnvironmentConfig(
    val sdkEnvironment: Environment,
    val auaCode: String,
    val auaPrivateKey: String
) {
    override fun toString() = "FaceAuthEnvironmentConfig(sdkEnvironment=$sdkEnvironment, auaCode=$auaCode)"

    companion object {
        fun fromBuildConfig(): FaceAuthEnvironmentConfig =
            if (BuildConfig.DEBUG) {
                FaceAuthEnvironmentConfig(
                    sdkEnvironment = Environment.STAGING,
                    auaCode = BuildConfig.FACE_AUA_CODE_STAGING,
                    auaPrivateKey = BuildConfig.FACE_AUA_PRIVATE_KEY_STAGING
                )
            } else {
                FaceAuthEnvironmentConfig(
                    sdkEnvironment = Environment.PROD,
                    auaCode = BuildConfig.FACE_AUA_CODE_PROD,
                    auaPrivateKey = BuildConfig.FACE_AUA_PRIVATE_KEY_PROD
                )
            }
    }
}
