package app.gov.uidai.capture.usecase.runner

import android.graphics.RectF
import android.util.Log
import android.util.Size
import app.gov.uidai.capture.domain.config.FingerResultStatus
import app.gov.uidai.capture.domain.model.CameraFrame
import app.gov.uidai.capture.domain.model.FingerResultData
import app.gov.uidai.capture.domain.model.ImageDataProvider
import app.gov.uidai.capture.domain.model.ImageProcessingMethod
import app.gov.uidai.capture.domain.model.ProcessingResult
import app.gov.uidai.capture.domain.model.Warning
import app.gov.uidai.capture.pref.PreferenceStore
import app.gov.uidai.capture.usecase.CutoutRectUtils
import app.gov.uidai.capture.usecase.ImageProcessor
import app.gov.uidai.capture.usecase.ProcessingSettings
import app.gov.uidai.capture.utils.RollingConfidence
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/**
 * Owns all three finger checks and the sticky-success reconciliation between them:
 * - HSV: fast, primary, runs every frame.
 * - Mediapipe: independent segmentation loop.
 * - YOLO: finger detector, result handed in from the YOLO distance loop.
 *
 * Rules:
 * - Any check's PASS applies immediately.
 * - A FAIL only applies if none of the other checks is currently holding a pass.
 *   Mediapipe's and YOLO's failures additionally need HSV to agree.
 *
 * Ticked externally from separate loops in ImageProcessor.
 */
class FingerCheckRunner(
    private val liveFinger: ImageProcessingMethod<FingerResultData>,
    private val mediapipeFinger: ImageProcessingMethod<FingerResultData>,
    private val provider: ImageProcessor.Provider,
    private val controller: ImageProcessor.Controller,
    private val listener: ImageProcessor.Listener,
    private val preferenceStore: PreferenceStore,
    private val coroutineScope: CoroutineScope
) {
    companion object {
        private const val TAG_HSV = "FINGER -- HSV"
        private const val TAG_MP = "FINGER -- Mediapipe"
        private const val TAG_YOLO = "FINGER -- YOLO"
    }

    private val confidence = RollingConfidence(windowSize = 4, requiredPassRate = 0.6f)
    private val hsvResult = AtomicReference<ProcessingResult<FingerResultData>?>(null)
    private val mediapipeResult = AtomicReference<ProcessingResult<FingerResultData>?>(null)
    private val yoloResult = AtomicReference<ProcessingResult<FingerResultData>?>(null)
    private val combinedResult = AtomicReference<ProcessingResult<FingerResultData>?>(null)

    val result: ProcessingResult<FingerResultData>? get() = combinedResult.get()
    val passed: Boolean get() = combinedResult.get()?.passed ?: false
    fun isConfident(): Boolean = confidence.isConfident()

    private fun hsvPassed() = hsvResult.get()?.passed == true
    private fun hsvFailed() = hsvResult.get()?.passed == false
    private fun mediapipePassed() = mediapipeResult.get()?.passed == true
    private fun yoloPassed() = yoloResult.get()?.passed == true

    fun runHsv(frame: CameraFrame, isCaptured: Boolean) {
        if (isCaptured) return
        try {
            val cutoutRect = provider.getCutoutRectInImageCoordinates(Size(frame.width, frame.height), frame.rotationDegrees)
            if (!CutoutRectUtils.isValid(cutoutRect)) {
                Log.w(TAG_HSV, "INVALID cutoutRect -- skipping this frame entirely")
                return
            }
            val (byteArray, byteArraySize) = frame.getByteArray(requiresCropping = true, cutoutRect = cutoutRect)
            val imageDataProvider = ImageDataProvider(byteArray, byteArraySize.width, byteArraySize.height, frame.rotationDegrees)
            if (preferenceStore.get(ProcessingSettings.SAVE_FINGER_CHECK_INPUT)) {
                coroutineScope.launch { controller.saveBitmap(imageDataProvider.getAsBitmap(), "FingerCheckInput") }
            }

            val result = liveFinger.run(imageDataProvider)
            imageDataProvider.clearCache()
            hsvResult.set(result)

            if (result.passed) {
                apply(result, cutoutRect, frame, isCaptured)
                confidence.record(true)
                Log.d(TAG_HSV, "passed=true confidence=${result.confidence}")
            } else {
                Log.d(TAG_HSV, "passed=false confidence=${result.confidence}")
                if (!mediapipePassed() && !yoloPassed()) {
                    apply(result, cutoutRect, frame, isCaptured)
                    confidence.record(false)
                } else {
                    Log.d(TAG_HSV, "failed but Mediapipe/YOLO holds success -- not overwriting")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG_HSV, "Error in HSV finger check", e)
        }
    }

    fun runMediapipe(frame: CameraFrame, isCaptured: Boolean) {
        if (isCaptured) return
        try {
            val cutoutRect = provider.getCutoutRectInImageCoordinates(Size(frame.width, frame.height), frame.rotationDegrees)
            if (!CutoutRectUtils.isValid(cutoutRect)) {
                Log.w(TAG_MP, "INVALID cutoutRect -- skipping this frame entirely")
                return
            }
            val (byteArray, byteArraySize) = frame.getByteArray(requiresCropping = false, cutoutRect = cutoutRect)
            val imageDataProvider = ImageDataProvider(byteArray, byteArraySize.width, byteArraySize.height, frame.rotationDegrees)

            val result = mediapipeFinger.run(imageDataProvider)
            imageDataProvider.clearCache()
            mediapipeResult.set(result)

            if (result.passed) {
                apply(result, cutoutRect, frame, isCaptured)
                confidence.record(true)
                Log.d(TAG_MP, "passed=true confidence=${result.confidence}")
            } else {
                Log.d(TAG_MP, "passed=false confidence=${result.confidence}")
                if (!hsvPassed() && !yoloPassed()) {
                    apply(result, cutoutRect, frame, isCaptured)
                    confidence.record(false)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG_MP, "Error in Mediapipe finger check", e)
        }
    }

    /** Called from the YOLO distance loop with the box it picked (null = no finger found). */
    fun runYolo(frame: CameraFrame, box: RectF?, isCaptured: Boolean) {
        if (isCaptured) return
        try {
            val cutoutRect = provider.getCutoutRectInImageCoordinates(Size(frame.width, frame.height), frame.rotationDegrees)
            if (!CutoutRectUtils.isValid(cutoutRect)) return

            val result: ProcessingResult<FingerResultData> = if (box != null) {
                ProcessingResult.Passed(data = FingerResultData(box = box), confidence = 1f)
            } else {
                ProcessingResult.Failed(
                    cause = Warning.NoFinger,
                    status = FingerResultStatus.RESULT_FINGER_NOT_DETECTED,
                    confidence = 0f
                )
            }
            yoloResult.set(result)

            if (result.passed) {
                apply(result, cutoutRect, frame, isCaptured)
                confidence.record(true)
                Log.d(TAG_YOLO, "passed=true box=${box?.width()?.toInt()}x${box?.height()?.toInt()}")
            } else {
                Log.d(TAG_YOLO, "passed=false")
                if (hsvFailed() && !mediapipePassed()) {
                    apply(result, cutoutRect, frame, isCaptured)
                    confidence.record(false)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG_YOLO, "Error in YOLO finger check", e)
        }
    }

    private fun apply(result: ProcessingResult<FingerResultData>, cutoutRect: RectF, frame: CameraFrame, isCaptured: Boolean) {
        when (result) {
            is ProcessingResult.Passed -> {
                listener.onFingerMaskResult(result.data.mask, frame.rotationDegrees)
                if (!isCaptured) controller.triggerFocusLock(result.data.box, cutoutRect, Size(frame.width, frame.height))
            }
            is ProcessingResult.Failed -> {
                result.data?.let { data ->
                    listener.onFingerMaskResult(null, frame.rotationDegrees)
                    if (!isCaptured) controller.triggerFocusLock(data.box, cutoutRect, Size(frame.width, frame.height))
                }
            }
        }
        combinedResult.set(result)
    }

    fun reset() {
        hsvResult.set(null)
        mediapipeResult.set(null)
        yoloResult.set(null)
        combinedResult.set(null)
        confidence.reset()
    }
}