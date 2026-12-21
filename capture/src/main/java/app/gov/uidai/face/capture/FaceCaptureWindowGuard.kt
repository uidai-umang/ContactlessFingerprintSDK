package app.gov.uidai.face.capture

import android.view.Window
import android.view.WindowManager

/** FLAG_SECURE for face capture and result screens (no screenshots, recents thumbnail or casting). */
object FaceCaptureWindowGuard {

    /**
     * Adds FLAG_SECURE to [window]. Returns a release function that clears it again, unless the
     * window was already secure before this call.
     */
    fun secure(window: Window): () -> Unit {
        val wasSecure = window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        return { if (!wasSecure) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}
