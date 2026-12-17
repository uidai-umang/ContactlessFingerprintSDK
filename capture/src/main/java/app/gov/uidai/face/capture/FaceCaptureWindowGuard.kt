package app.gov.uidai.face.capture

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.WindowManager
import com.uidai.facedetection.FaceAuthPreviewActivity

/** Adds FLAG_SECURE to the AAR's capture screen (it doesn't set it itself). */
object FaceCaptureWindowGuard {
    @Volatile private var installed = false

    fun install(app: Application) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                    if (activity is FaceAuthPreviewActivity) {
                        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
                override fun onActivityStarted(activity: Activity) {}
                override fun onActivityResumed(activity: Activity) {}
                override fun onActivityPaused(activity: Activity) {}
                override fun onActivityStopped(activity: Activity) {}
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
                override fun onActivityDestroyed(activity: Activity) {}
            })
            installed = true
        }
    }
}
