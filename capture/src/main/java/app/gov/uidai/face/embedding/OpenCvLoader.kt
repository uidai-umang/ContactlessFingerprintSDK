package app.gov.uidai.face.embedding

import app.gov.uidai.face.model.FaceAuthException
import org.opencv.android.OpenCVLoader
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loads libopencv_java3.so (src/main/jniLibs) once. Mitra falls back to OpenCV Manager
 * (initAsync); we don't ship it, so a failed load is a typed error.
 */
@Singleton
class OpenCvLoader @Inject constructor() {

    @Volatile private var loaded = false

    @Synchronized
    fun ensureLoaded() {
        if (loaded) return
        if (!OpenCVLoader.initDebug()) throw FaceAuthException.OpenCvNotLoaded()
        loaded = true
    }

    val isLoaded: Boolean get() = loaded
}
