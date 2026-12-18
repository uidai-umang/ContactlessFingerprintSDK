package app.gov.uidai.face.embedding

import com.google.gson.Gson
import com.google.gson.JsonParseException

/** The capture AAR's keyJson. Same shape as Mitra's LandMark (models/facelandmark). */
data class FaceLandmarks(
    val leftEye: LeftEye?,
    val mouthBottom: MouthBottom?,
    val mouthLeft: MouthLeft?,
    val mouthRight: MouthRight?,
    val noseBase: NoseBase?,
    val rightEye: RightEye?
) {
    data class LeftEye(val leftEyeX: Double, val leftEyeY: Double)
    data class MouthBottom(val mouthBottomX: Double, val mouthBottomY: Double)
    data class MouthLeft(val mouthLeftX: Double, val mouthLeftY: Double)
    data class MouthRight(val mouthRightX: Double, val mouthRightY: Double)
    data class NoseBase(val noseBaseX: Double, val noseBaseY: Double)
    data class RightEye(val rightEyeX: Double, val rightEyeY: Double)

    companion object {
        /** = Mitra extractLandmarkFromString: null unless all six parts are present. */
        fun parse(json: String): FaceLandmarks? {
            val landmarks = try {
                Gson().fromJson(json, FaceLandmarks::class.java)
            } catch (e: JsonParseException) {
                null
            } ?: return null
            val parts = listOf(
                landmarks.leftEye, landmarks.rightEye, landmarks.noseBase,
                landmarks.mouthLeft, landmarks.mouthRight, landmarks.mouthBottom
            )
            return landmarks.takeIf { parts.none { it == null } }
        }
    }
}
