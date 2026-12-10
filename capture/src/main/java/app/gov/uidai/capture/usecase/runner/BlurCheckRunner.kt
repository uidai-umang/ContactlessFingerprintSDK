package app.gov.uidai.capture.usecase.runner

import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import app.gov.uidai.capture.domain.config.BlurSettings
import app.gov.uidai.capture.domain.model.CameraFrame
import app.gov.uidai.capture.domain.model.ImageDataProvider
import app.gov.uidai.capture.domain.model.ImageProcessingMethod
import app.gov.uidai.capture.domain.model.ProcessingResult
import app.gov.uidai.capture.pref.PreferenceStore
import app.gov.uidai.capture.usecase.ImageProcessor
import app.gov.uidai.capture.usecase.guideBoxCrop
import app.gov.uidai.capture.utils.BlurGate
import app.gov.uidai.capture.utils.RollingConfidence
import app.gov.uidai.capture.utils.extension.cropNV21
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.selects.select
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class BlurCheckRunner(
    private val laplacianBlur: ImageProcessingMethod<Unit>,
    private val densenetBlur: ImageProcessingMethod<Unit>,
    private val provider: ImageProcessor.Provider,
    private val preferenceStore: PreferenceStore,
    private val latestFingerBox: () -> Pair<RectF, Long>?,
    private val onBlurResult: (frame: CameraFrame, confidence: Float, passed: Boolean) -> Unit
) {
    companion object {
        private const val TAG = "BlurCheckRunner"

        // YOLO runs every 400 ms; an older box no longer matches the frame.
        private const val FINGER_BOX_MAX_AGE_MS = 1000L

        // Extra margin around the YOLO box, for finger movement since YOLO ran.
        private const val FINGER_BOX_PADDING = 0.1f
    }

    private val confidence = RollingConfidence(windowSize = 5, requiredPassRate = 0.7f)

    // Laplacian score = fingertip ridge/grain ratio: sharp 0.25+, blurry <= 0.18 (Vivo, 08-Dec).
    private val laplacianGate =
        BlurGate(targetThreshold = 0.22f, fallbackThreshold = 0.21f, maxWaitMs = 1500L)
    private val densenetGate: BlurGate by lazy {
        val threshold = preferenceStore.get(BlurSettings.THRESHOLD)
        BlurGate(targetThreshold = threshold, fallbackThreshold = threshold, maxWaitMs = 3_000L)
    }

    @Volatile
    var isPassed: Boolean = false
        private set

    @Volatile
    var lastConfidence: Float = 0f
        private set

    private val densenetBusy = AtomicBoolean(false)

    fun currentThreshold(): Float = laplacianGate.currentThreshold()
    fun isConfident(): Boolean = confidence.isConfident()

    private data class NamedResult(
        val methodName: String,
        val result: ProcessingResult<Unit>,
        val passed: Boolean
    )

    suspend fun run(frame: CameraFrame) {
        try {
            val guideCrop = provider.guideBoxCrop(frame) ?: return

            val winner = checkBlur(guideCrop) { fingerBoxCrop(frame) }
            if (winner == null) {
                Log.w(TAG, "Both Laplacian and DenseNet failed for this frame")
                return
            }

            val (methodName, blurResult, passed) = winner
            Log.d(TAG, "Blur result via $methodName: passed=$passed confidence=${blurResult.confidence}")

            lastConfidence = blurResult.confidence
            isPassed = passed
            confidence.record(passed)
            onBlurResult(frame, blurResult.confidence, passed)
        } catch (e: Exception) {
            Log.e(TAG, "Error in Blur processing", e)
        }
    }

    /**
     * Runs Laplacian (on the guide-box crop) and DenseNet (on the YOLO finger crop) in parallel.
     * Returns as soon as either passes; returns a failed result only when neither passes.
     */
    private suspend fun checkBlur(
        laplacianInput: ImageDataProvider,
        densenetInput: () -> ImageDataProvider?
    ): NamedResult? {
        // Launch in the blur loop's own coroutine, so we don't wait for the slower check.
        val loopScope = CoroutineScope(currentCoroutineContext())

        val lap = loopScope.async(Dispatchers.Default) {
            runCheck("Laplacian", laplacianBlur, laplacianInput, laplacianGate)
        }

        // Skip DenseNet if the previous frame's call is still running, otherwise calls pile up.
        if (!densenetBusy.compareAndSet(false, true)) return lap.await()

        // No fresh finger box: DenseNet sits this frame out (never scores another crop).
        val fingerCrop = densenetInput()
        if (fingerCrop == null) {
            densenetBusy.set(false)
            return lap.await()
        }

        val dn = loopScope.async(Dispatchers.Default) {
            try {
                runCheck("DenseNet", densenetBlur, fingerCrop, densenetGate)
            } finally {
                densenetBusy.set(false)
            }
        }

        val first = select {
            lap.onAwait { it }
            dn.onAwait { it }
        }
        if (first?.passed == true) return first

        val second = if (lap.isCompleted) dn.await() else lap.await()
        if (second?.passed == true) return second

        return first ?: second
    }

    private fun runCheck(
        name: String,
        check: ImageProcessingMethod<Unit>,
        input: ImageDataProvider,
        gate: BlurGate
    ): NamedResult? = try {
        val r = check.run(input)
        NamedResult(name, r, r.confidence >= gate.currentThreshold())
    } catch (e: Exception) {
        Log.e(TAG, "$name check failed", e)
        null
    }

    /** [frame] cropped to the latest YOLO finger box, or null if there is no fresh box. */
    private fun fingerBoxCrop(frame: CameraFrame): ImageDataProvider? {
        val (box, boxTime) = latestFingerBox() ?: return null
        if (abs(frame.timestamp - boxTime) > FINGER_BOX_MAX_AGE_MS) return null

        val rect = uprightToSensor(box, frame)
        val (bytes, _) = frame.getByteArray(requiresCropping = false, cutoutRect = RectF())
        val (crop, size) = bytes.cropNV21(frame.width, frame.height, rect)
        if (size.width <= 0 || size.height <= 0) return null
        return ImageDataProvider(crop, size.width, size.height, frame.rotationDegrees)
    }

    /** YOLO box (upright frame px) -> sensor-orientation rect, padded and kept inside the frame. */
    private fun uprightToSensor(b: RectF, frame: CameraFrame): Rect {
        val w = frame.width.toFloat()
        val h = frame.height.toFloat()
        val r = when (frame.rotationDegrees) {
            90 -> RectF(b.top, h - b.right, b.bottom, h - b.left)
            180 -> RectF(w - b.right, h - b.bottom, w - b.left, h - b.top)
            270 -> RectF(w - b.bottom, b.left, w - b.top, b.right)
            else -> RectF(b)
        }
        val padX = r.width() * FINGER_BOX_PADDING
        val padY = r.height() * FINGER_BOX_PADDING
        return Rect(
            (r.left - padX).toInt().coerceAtLeast(0),
            (r.top - padY).toInt().coerceAtLeast(0),
            (r.right + padX).toInt().coerceAtMost(frame.width),
            (r.bottom + padY).toInt().coerceAtMost(frame.height)
        )
    }

    fun reset() {
        isPassed = false
        lastConfidence = 0f
        confidence.reset()
        laplacianGate.reset()
        densenetGate.reset()
    }
}