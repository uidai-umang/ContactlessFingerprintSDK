package app.gov.uidai.capture.domain.method.blur

import app.gov.uidai.capture.domain.model.Error
import app.gov.uidai.capture.domain.model.ImageDataProvider
import app.gov.uidai.capture.domain.model.ImageProcessingMethod
import app.gov.uidai.capture.domain.model.ProcessingResult
import app.gov.uidai.capture.domain.model.Warning
import com.chaquo.python.Python

// Fast live blur check (Stage 1). Score = fingertip ridge/grain ratio from
// blur_detector_laplacian.py -- a different scale from DenseNet's 0-1, so the two
// thresholds are not comparable. DenseNet stays the final approval in Stage 2.
class LaplacianBlurMethod(
    private val minVariance: Float
) : ImageProcessingMethod<Unit> {

    private val laplacianModule = Python.getInstance().getModule("blur_detector_laplacian")

    override fun run(provider: ImageDataProvider): ProcessingResult<Unit> {
        return try {
            val score = laplacianModule.callAttr(
                "main", provider.getAsByteArray(), provider.width, provider.height, provider.rotationDegrees
            ).toFloat()

            if (score >= minVariance) {
                ProcessingResult.Passed(data = Unit, confidence = score)
            } else {
                ProcessingResult.Failed(cause = Warning.Blur, status = -1, confidence = score)
            }
        } catch (e: Exception) {
            ProcessingResult.Failed(
                cause = Error.SomethingWentWrong,
                status = -1, confidence = 0f, exception = e
            )
        }
    }
}