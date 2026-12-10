package app.gov.uidai.capture.domain.method.blur

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import app.gov.uidai.capture.domain.config.BlurConfig
import app.gov.uidai.capture.domain.model.Error
import app.gov.uidai.capture.domain.model.ImageDataProvider
import app.gov.uidai.capture.domain.model.ImageProcessingMethod
import app.gov.uidai.capture.domain.model.ProcessingResult
import app.gov.uidai.capture.domain.model.Warning
import com.chaquo.python.Python
import java.nio.ByteBuffer

/**
 * @param cropToFinger crop to the Otsu finger box before scoring. Off for Stage 1, which
 * already hands over the YOLO finger crop; on for Stage 2, which passes the guide-box crop.
 */
class DensenetBlurMethod(
    private val context: Context,
    private val blurConfig: BlurConfig,
    private val cropToFinger: Boolean = true
) : ImageProcessingMethod<Unit> {
    companion object {
        private val TAG = DensenetBlurMethod::class.simpleName
    }

    private val densenetBlur by lazy {
        DensenetBlur(context, blurConfig.modelPath)
    }

    private val fingerSegmentModule by lazy {
        Python.getInstance().getModule("blur_detector_laplacian")
    }

    override fun run(provider: ImageDataProvider): ProcessingResult<Unit> {
        if (!blurConfig.enabled) {
            return ProcessingResult.Passed(data = Unit, confidence = 1.0f)
        }
        return try {
            val upright = provider.getAsUprightBitmap()
            val (input, cropLabel) =
                if (cropToFinger) cropToFingerIfPossible(upright) else upright to "asGiven"

            val blurResult = densenetBlur.detectBlur(input, blurConfig.threshold)
            val passed = blurResult?.isSharp ?: false
            val confidence = blurResult?.confidence ?: 0f
            Log.d(TAG, "DenseNet confidence=$confidence passed=$passed crop=$cropLabel")

            if (passed) {
                ProcessingResult.Passed(data = Unit, confidence = confidence)
            } else {
                ProcessingResult.Failed(cause = Warning.Blur, status = -1, confidence = confidence)
            }
        } catch (e: Exception) {
            ProcessingResult.Failed(
                cause = Error.SomethingWentWrong,
                status = -1,
                confidence = 0f,
                exception = e
            )
        }
    }

    /** Crops to the finger box from blur_detector_laplacian; whole frame if no finger is found. */
    private fun cropToFingerIfPossible(bitmap: Bitmap): Pair<Bitmap, String> {
        return try {
            val argbBitmap = if (bitmap.config == Bitmap.Config.ARGB_8888) {
                bitmap
            } else {
                bitmap.copy(Bitmap.Config.ARGB_8888, false)
            }
            val buffer = ByteBuffer.allocate(argbBitmap.byteCount)
            argbBitmap.copyPixelsToBuffer(buffer)

            val bboxList = fingerSegmentModule.callAttr(
                "get_finger_bbox_from_rgba", buffer.array(), argbBitmap.width, argbBitmap.height
            ).asList()
            if (bboxList.size < 4) return bitmap to "wholeFrame"

            val x = bboxList[0].toInt().coerceIn(0, argbBitmap.width - 1)
            val y = bboxList[1].toInt().coerceIn(0, argbBitmap.height - 1)
            val w = bboxList[2].toInt().coerceAtMost(argbBitmap.width - x)
            val h = bboxList[3].toInt().coerceAtMost(argbBitmap.height - y)
            if (w <= 0 || h <= 0) return bitmap to "degenerateBbox"

            Bitmap.createBitmap(argbBitmap, x, y, w, h) to "bbox_${x}_${y}_${w}x$h"
        } catch (e: Exception) {
            Log.w(TAG, "Finger crop failed, scoring whole frame", e)
            bitmap to "cropFailed"
        }
    }
}