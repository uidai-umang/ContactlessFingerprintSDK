package app.gov.uidai.face.capture

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import app.gov.uidai.capture.BuildConfig
import app.gov.uidai.face.config.FaceConfig
import com.uidai.facedetection.FaceAuthPreviewActivity
import com.uidai.facedetection.sharedPref.ISharedPreferenceHandler.Mode
import com.uidai.facedetection.sharedPref.SharedPreferenceHandlerImpl
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FaceCaptureInput(val txnId: String)

sealed interface FaceCaptureResult {
    class Captured(
        val imageBase64: String,
        val landmarkJson: String,
        val cameraUsed: String?,
        val faceRatio: Float,
        val livenessMessage: String?,
        /** = Mitra: livenessMessage == getString(R.string.liveness_failed). */
        val livenessFailed: Boolean
    ) : FaceCaptureResult
    data object Back : FaceCaptureResult
    data object Backgrounded : FaceCaptureResult
    data object Timeout : FaceCaptureResult
    data class Failed(val code: Int, val message: String?) : FaceCaptureResult
}

/** Launches faceRdModule's FaceAuthPreviewActivity with the same extras as Mitra's beginCapture(). */
class FaceCaptureContract(
    context: Context,
    private val config: FaceConfig
) : ActivityResultContract<FaceCaptureInput, FaceCaptureResult>() {

    private val appContext = context.applicationContext

    override fun createIntent(context: Context, input: FaceCaptureInput): Intent {
        FaceCaptureWindowGuard.install(appContext as Application)
        clearImage()
        return Intent(context, FaceAuthPreviewActivity::class.java)
            .putExtra(APP_VERSION, FaceConfig.MODEL_APP_VERSION)
            .putExtra(APP_VERSION_NAME, FaceConfig.MODEL_APP_VERSION)
            .putExtra(FLAVOR, config.flavor)
            .putExtra(TXN_ID, input.txnId)
            .putExtra(DATE_TIME, SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ENGLISH).format(Date()))
            .putExtra(IS_DEBUG_ENABLE, BuildConfig.DEBUG)
            .putExtra(CAMERA_USAGE, "F")
            .putExtra(CAMERA_TOGGLE, "Y")
            .putExtra(AUA_CODE, "000")
            .putExtra(AUA_NAME, "Pehchaan")
            .putExtra(PROFILE_ADDITION, false)
            .putExtra(FLOW_TYPE, "OnBoarding")
    }

    override fun parseResult(resultCode: Int, intent: Intent?): FaceCaptureResult = when (resultCode) {
        RESULT_CAPTURED -> {
            val image = readImage()
            clearImage()
            // The AAR also returns 19800 when it fails to initialise (sendResultInException).
            if (intent?.hasExtra(OCCURRED_EXCEPTION) == true) {
                FaceCaptureResult.Failed(resultCode, "SDK init failed: ${intent.getStringExtra(OCCURRED_EXCEPTION)}")
            } else if (image.isEmpty()) {
                FaceCaptureResult.Failed(resultCode, "Empty image")
            } else {
                FaceCaptureResult.Captured(
                    imageBase64 = image,
                    landmarkJson = intent?.getStringExtra(KEY_JSON).orEmpty(),
                    cameraUsed = intent?.getStringExtra(CAMERA_USED),
                    faceRatio = intent?.getFloatExtra(FACE_RATIO, 0f) ?: 0f,
                    livenessMessage = intent?.getStringExtra(KEY_LIVENESS_MESSAGE),
                    livenessFailed = intent?.getStringExtra(KEY_LIVENESS_MESSAGE) ==
                        appContext.getString(com.uidai.facedetection.R.string.liveness_failed)
                )
            }
        }
        RESULT_BACK -> FaceCaptureResult.Back
        RESULT_BACKGROUNDED -> FaceCaptureResult.Backgrounded
        RESULT_TIMEOUT -> FaceCaptureResult.Timeout
        else -> FaceCaptureResult.Failed(resultCode, intent?.getStringExtra(ERROR_MESSAGE))
    }

    // The AAR hands the image back through its own prefs, not the result Intent.
    private fun readImage(): String {
        val prefs = SharedPreferenceHandlerImpl(appContext)
        return prefs.get(KEY_FULL_IMAGE, "", Mode.CIPHER).orEmpty()
            .ifEmpty { prefs.get(KEY_FULL_IMAGE, "", Mode.PLAIN).orEmpty() }
    }

    // Mitra never clears it; we do so the image doesn't sit in prefs after capture.
    private fun clearImage() {
        val prefs = SharedPreferenceHandlerImpl(appContext)
        prefs.put(KEY_FULL_IMAGE, null, Mode.CIPHER)
        prefs.put(KEY_FULL_IMAGE, null, Mode.PLAIN)
    }

    // Values copied from com.uidai.facedetection.utils.Constants.
    private companion object {
        const val APP_VERSION = "AppVersion"
        const val APP_VERSION_NAME = "AppVersionName"
        const val FLAVOR = "Flavor"
        const val TXN_ID = "TxnId"
        const val DATE_TIME = "DateAndTime"
        const val IS_DEBUG_ENABLE = "isDebugEnable"
        const val CAMERA_USAGE = "cameraUsage"
        const val CAMERA_TOGGLE = "cameraToggle"
        const val AUA_CODE = "auaCode"
        const val AUA_NAME = "auaName"
        const val PROFILE_ADDITION = "ProfileAddition"
        const val FLOW_TYPE = "FlowType"

        const val KEY_FULL_IMAGE = "keyFullImage"
        const val KEY_JSON = "keyJson"
        const val KEY_LIVENESS_MESSAGE = "keyLivenessMessage"
        const val CAMERA_USED = "CameraUsed"
        const val FACE_RATIO = "FaceRatio"
        const val ERROR_MESSAGE = "ErrorMessage"
        const val OCCURRED_EXCEPTION = "occurred_exception"

        const val RESULT_CAPTURED = 19800
        const val RESULT_BACK = 100
        const val RESULT_BACKGROUNDED = 101
        const val RESULT_TIMEOUT = 102
    }
}
