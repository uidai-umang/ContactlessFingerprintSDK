package app.gov.uidai.capture.usecase

import android.graphics.Rect
import android.graphics.RectF
import android.util.Size
import app.gov.uidai.capture.domain.model.CameraFrame
import app.gov.uidai.capture.domain.model.ImageDataProvider
import app.gov.uidai.capture.utils.extension.cropNV21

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

// Extra margin around the YOLO finger box, for finger movement since YOLO ran.
private const val FINGER_BOX_PADDING = 0.1f

/**
 * [this] frame cropped to a YOLO finger box (upright full-frame px), padded and kept
 * inside the frame. Null if the crop comes out empty.
 */
fun CameraFrame.cropToFingerBox(box: RectF): ImageDataProvider? {
    val rect = uprightToSensor(box)
    val (bytes, _) = getByteArray(requiresCropping = false, cutoutRect = RectF())
    val (crop, size) = bytes.cropNV21(width, height, rect)
    if (size.width <= 0 || size.height <= 0) return null
    return ImageDataProvider(crop, size.width, size.height, rotationDegrees)
}

/** Upright-frame box -> sensor-orientation rect, padded by [FINGER_BOX_PADDING]. */
private fun CameraFrame.uprightToSensor(b: RectF): Rect {
    val w = width.toFloat()
    val h = height.toFloat()
    val r = when (rotationDegrees) {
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
        (r.right + padX).toInt().coerceAtMost(width),
        (r.bottom + padY).toInt().coerceAtMost(height)
    )
}