package app.gov.uidai.capture.usecase.runner

import android.annotation.SuppressLint
import android.os.SystemClock
import android.util.Log
import android.util.Size
import app.gov.uidai.capture.domain.config.BlurSettings
import app.gov.uidai.capture.domain.model.CameraFrame
import app.gov.uidai.capture.domain.model.ImageDataProvider
import app.gov.uidai.capture.domain.model.ImageProcessingMethod
import app.gov.uidai.capture.pref.PreferenceStore
import app.gov.uidai.capture.usecase.CutoutRectUtils
import app.gov.uidai.capture.usecase.ImageProcessor
import app.gov.uidai.capture.usecase.ProcessingSettings
import app.gov.uidai.capture.utils.BlurGate
import app.gov.uidai.capture.utils.RollingConfidence
import app.gov.uidai.capture.domain.model.ProcessingResult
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
    private val controller: ImageProcessor.Controller,
    private val preferenceStore: PreferenceStore,
    private val onBlurResult: (frame: CameraFrame, confidence: Float, passed: Boolean) -> Unit
) {
    companion object {
        private const val TAG = "BlurCheckRunner"
    }

    private val confidence = RollingConfidence(windowSize = 5, requiredPassRate = 0.7f)

    private val laplacianGate = BlurGate(targetThreshold = 230f, fallbackThreshold = 200f, maxWaitMs = 1500L)
    private val densenetGate: BlurGate by lazy {
        val threshold = preferenceStore.get(BlurSettings.THRESHOLD)
        BlurGate(targetThreshold = threshold, fallbackThreshold = threshold, maxWaitMs = 3_000L)
    }

    @Volatile var isPassed: Boolean = false
        private set
    @Volatile var lastConfidence: Float = 0f
        private set

    private val densenetBusy = AtomicBoolean(false)
    private var lastFailSaveMs = 0L

    fun currentThreshold(): Float = laplacianGate.currentThreshold()
    fun isConfident(): Boolean = confidence.isConfident()

    private data class NamedResult(val methodName: String, val result: ProcessingResult<Unit>, val passed: Boolean)

    @SuppressLint("DefaultLocale")
    suspend fun run(frame: CameraFrame) {
        try {
            if (provider.previewSize.width == 0 || provider.previewSize.height == 0) return
            val cutoutRect = provider.getCutoutRectInImageCoordinates(
                Size(frame.width, frame.height), frame.rotationDegrees
            )
            if (!CutoutRectUtils.isValid(cutoutRect)) return
            val (croppedByteArray, croppedByteArraySize) = frame.getByteArray(
                requiresCropping = true, cutoutRect = cutoutRect
            )
            val imageDataProvider = ImageDataProvider(
                croppedByteArray, croppedByteArraySize.width, croppedByteArraySize.height, frame.rotationDegrees
            )

            val winner = checkBlur(imageDataProvider)

            if (winner == null) {
                Log.w(TAG, "Both Laplacian and DenseNet failed for this frame")
                return
            }

            val (methodName, blurResult, passed) = winner
            val gateForWinner = if (methodName == "Laplacian") laplacianGate else densenetGate

            if (preferenceStore.get(ProcessingSettings.SAVE_BLUR_INPUT)) {
                val confFormatted = String.format("%.2f", blurResult.confidence).removePrefix("0")
                controller.saveBitmap(imageDataProvider.getAsUprightBitmap(), "BlurInput($methodName,$confFormatted)")
            }
            if (preferenceStore.get(ProcessingSettings.SAVE_SHARP_IMAGES) &&
                blurResult.confidence >= gateForWinner.currentThreshold()
            ) {
                val confFormatted = String.format("%.2f", blurResult.confidence).removePrefix("0")
                controller.saveBitmap(imageDataProvider.getAsUprightBitmap(), "SharpImage($methodName,$confFormatted)")
            }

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
     * Runs Laplacian and DenseNet in parallel.
     * Returns as soon as either passes; returns a failed result only when neither passes.
     */
    private suspend fun checkBlur(input: ImageDataProvider): NamedResult? {
        // Launch in the blur loop's own coroutine, so we don't wait for the slower check.
        val loopScope = CoroutineScope(currentCoroutineContext())

        val lap = loopScope.async(Dispatchers.Default) {
            timedCheck("Laplacian", laplacianBlur, input, laplacianGate)
        }

        // Skip DenseNet if the previous frame's call is still running, otherwise calls pile up.
        if (!densenetBusy.compareAndSet(false, true)) return lap.await()

        val dn = loopScope.async(Dispatchers.Default) {
            try {
                timedCheck("DenseNet", densenetBlur, input, densenetGate)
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

        saveStage1BlurFail(input, first, second)
        return first ?: second
    }

    private fun timedCheck(
        name: String,
        check: ImageProcessingMethod<Unit>,
        input: ImageDataProvider,
        gate: BlurGate
    ): NamedResult? = try {
        val t0 = SystemClock.uptimeMillis()
        val r = check.run(input)
        Log.d(TAG, "CALL_DURATION $name=${SystemClock.uptimeMillis() - t0}ms confidence=${r.confidence}")
        NamedResult(name, r, r.confidence >= gate.currentThreshold())
    } catch (e: Exception) {
        Log.e(TAG, "$name check failed", e)
        null
    }

    @SuppressLint("DefaultLocale")
    private suspend fun saveStage1BlurFail(input: ImageDataProvider, a: NamedResult?, b: NamedResult?) {
        val now = SystemClock.uptimeMillis()
        if (now - lastFailSaveMs < 1_000L) return
        lastFailSaveMs = now
        val scores = listOfNotNull(a, b).joinToString("_") {
            "${it.methodName}${String.format("%.2f", it.result.confidence)}"
        }
        controller.saveBitmap(input.getAsUprightBitmap(), "S1_FAIL_$scores")
    }

    fun reset() {
        isPassed = false
        lastConfidence = 0f
        laplacianGate.reset()
        densenetGate.reset()
    }
}