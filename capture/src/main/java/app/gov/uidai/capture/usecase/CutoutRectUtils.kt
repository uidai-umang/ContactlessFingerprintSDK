package app.gov.uidai.capture.usecase

import android.graphics.RectF
import android.util.Size
import app.gov.uidai.capture.domain.model.CameraFrame
import app.gov.uidai.capture.domain.model.ImageDataProvider

object CutoutRectUtils {
    fun isValid(rect: RectF): Boolean =
        !rect.left.isNaN() && !rect.top.isNaN() &&
                !rect.right.isNaN() && !rect.bottom.isNaN() &&
                rect.left.isFinite() && rect.top.isFinite() &&
                rect.right.isFinite() && rect.bottom.isFinite() &&
                rect.width() > 0f && rect.height() > 0f
}

/**
 * The guide box of [frame] in image coordinates, or null if it isn't valid yet
 * (the preview hasn't been laid out). Callers just skip the frame -- no log,
 * because this happens on every frame until the preview is ready.
 */
fun ImageProcessor.Provider.guideBox(frame: CameraFrame): RectF? =
    getCutoutRectInImageCoordinates(Size(frame.width, frame.height), frame.rotationDegrees)
        .takeIf { CutoutRectUtils.isValid(it) }

/** [frame] cropped to [guideBox], ready for the checks. The crop is cached on the frame. */
fun CameraFrame.cropTo(guideBox: RectF): ImageDataProvider {
    val (bytes, size) = getByteArray(requiresCropping = true, cutoutRect = guideBox)
    return ImageDataProvider(bytes, size.width, size.height, rotationDegrees)
}

/** Guide-box crop of [frame], or null if the guide box isn't valid yet. */
fun ImageProcessor.Provider.guideBoxCrop(frame: CameraFrame): ImageDataProvider? =
    guideBox(frame)?.let { frame.cropTo(it) }