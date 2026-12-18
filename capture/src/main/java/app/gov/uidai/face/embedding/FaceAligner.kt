package app.gov.uidai.face.embedding

import android.graphics.Bitmap
import app.gov.uidai.face.model.FaceAuthException
import org.opencv.calib3d.Calib3d
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import javax.inject.Inject
import javax.inject.Singleton
import org.opencv.android.Utils as CvUtils

/**
 * Port of Mitra registration/utils/Utils.kt getFaceCroppedImg + getMatrix: ArcFace 112x112
 * 5-point template scaled to 300x300, estimateAffinePartial2D, warpAffine -> 300x300 ARGB_8888.
 */
@Singleton
class FaceAligner @Inject constructor(private val openCv: OpenCvLoader) {

    fun align(image: Bitmap, landmarks: FaceLandmarks): Bitmap {
        openCv.ensureLoaded()
        val leftEye = landmarks.leftEye ?: throw FaceAuthException.LandmarksMissing()
        val rightEye = landmarks.rightEye ?: throw FaceAuthException.LandmarksMissing()
        val nose = landmarks.noseBase ?: throw FaceAuthException.LandmarksMissing()
        val mouthLeft = landmarks.mouthLeft ?: throw FaceAuthException.LandmarksMissing()
        val mouthRight = landmarks.mouthRight ?: throw FaceAuthException.LandmarksMissing()

        val destMat = getMatrix(
            38.2946 * 300 / 112, 51.6963 * 300 / 112,
            73.5318 * 300 / 112, 51.5014 * 300 / 112,
            56.0252 * 300 / 112, 71.7366 * 300 / 112,
            41.5493 * 300 / 112, 92.3655 * 300 / 112,
            70.7299 * 300 / 112, 92.2041 * 300 / 112
        )
        val srcMat = getMatrix(
            leftEye.leftEyeX, leftEye.leftEyeY,
            rightEye.rightEyeX, rightEye.rightEyeY,
            nose.noseBaseX, nose.noseBaseY,
            mouthLeft.mouthLeftX, mouthLeft.mouthLeftY,
            mouthRight.mouthRightX, mouthRight.mouthRightY
        )
        val affine = Calib3d.estimateAffinePartial2D(srcMat, destMat)
        // Mitra passes an empty transform straight to warpAffine; fail fast instead.
        if (affine.empty()) {
            release(srcMat, destMat, affine)
            throw FaceAuthException.AlignmentFailed()
        }
        val imgMat = Mat(image.height, image.width, CvType.CV_32FC3)
        CvUtils.bitmapToMat(image, imgMat)
        val warped = Mat(300, 300, CvType.CV_32FC3)
        Imgproc.warpAffine(imgMat, warped, affine, Size(300.0, 300.0))
        val bitmap = Bitmap.createBitmap(warped.cols(), warped.rows(), Bitmap.Config.ARGB_8888)
        CvUtils.matToBitmap(warped, bitmap)
        release(srcMat, destMat, affine, imgMat, warped)
        return bitmap
    }

    private fun getMatrix(
        v: Double, v2: Double, v3: Double,
        v4: Double, v5: Double, v6: Double,
        v7: Double, v8: Double, v9: Double,
        v10: Double
    ): Mat {
        val srcArray = arrayOf(
            doubleArrayOf(v, v2), doubleArrayOf(v3, v4),
            doubleArrayOf(v5, v6), doubleArrayOf(v7, v8),
            doubleArrayOf(v9, v10)
        )
        val srcMat = Mat(5, 2, CvType.CV_32FC1)
        for (row in 0..4) {
            for (col in 0..1) srcMat.put(row, col, srcArray[row][col])
        }
        return srcMat
    }

    private fun release(vararg mats: Mat) = mats.forEach { it.release() }
}
