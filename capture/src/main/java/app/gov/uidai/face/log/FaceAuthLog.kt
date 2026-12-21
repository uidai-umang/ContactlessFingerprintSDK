package app.gov.uidai.face.log

import android.util.Log
import app.gov.uidai.capture.BuildConfig
import javax.inject.Inject

/**
 * The only way face-auth code logs. Its parameters are the whole allowed content:
 * flow state, error code and txnId. Never the UID, PID, image, tokens or approval.
 */
fun interface FaceAuthLog {
    fun log(state: String, code: String?, txnId: String?)
}

/** Logcat under tag "FaceAuth", debug builds only. */
class LogcatFaceAuthLog @Inject constructor() : FaceAuthLog {
    override fun log(state: String, code: String?, txnId: String?) {
        if (!BuildConfig.DEBUG) return
        Log.i(TAG, buildString {
            append("state=").append(state)
            code?.let { append(" code=").append(it) }
            txnId?.let { append(" txnId=").append(it) }
        })
    }

    private companion object {
        const val TAG = "FaceAuth"
    }
}
