package app.gov.uidai.capture.usecase.runner

import android.graphics.RectF
import android.util.Log
import app.gov.uidai.capture.domain.config.BlurSettings
import app.gov.uidai.capture.domain.model.CameraFrame
import app.gov.uidai.capture.domain.model.ImageDataProvider
import app.gov.uidai.capture.domain.model.ImageProcessingMethod
import app.gov.uidai.capture.domain.model.ProcessingResult
import app.gov.uidai.capture.pref.PreferenceStore
import app.gov.uidai.capture.usecase.ImageProcessor
import app.gov.uidai.capture.usecase.cropToFingerBox
import app.gov.uidai.capture.usecase.guideBoxCrop
import app.gov.uidai.capture.utils.BlurGate
import app.gov.uidai.capture.utils.RollingConfidence
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.selects.select
import java.util.concurrent.atomic.AtomicBoolean

class BlurCheckRunner(
    private val laplacianBlur: ImageProcessingMethod<Unit>,
    private val densenetBlur: ImageProcessingMethod<Unit>,
    private val provider: ImageProcessor.Provider,
    private val preferenceStore: PreferenceStore,
    private val fingerBoxFor: (CameraFrame) -> RectF?,
    private val isAtRightDistance: () -> Boolean,
    private val onBlurResult: (frame: CameraFrame, confidence: Float, passed: Boolean) -> Unit
) {
    companion object {
        private const val TAG = "BlurCheckRunner"
    }

    private val confidence = RollingConfidence(windowSize = 5, requiredPassRate = 0.8f)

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

        // DenseNet is only reliable near the working distance: too far/close blurry fingers scored up to 0.98.
        if (!isAtRightDistance()) return lap.await()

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

    /** [frame] cropped to the YOLO finger box nearest its time, or null if there is none. */
    private fun fingerBoxCrop(frame: CameraFrame): ImageDataProvider? =
        fingerBoxFor(frame)?.let { frame.cropToFingerBox(it) }

    fun reset() {
        isPassed = false
        lastConfidence = 0f
        confidence.reset()
        laplacianGate.reset()
        densenetGate.reset()
    }
}