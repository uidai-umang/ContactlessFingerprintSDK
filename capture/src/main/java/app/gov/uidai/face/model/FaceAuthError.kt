package app.gov.uidai.face.model

/**
 * Typed failures before TOKENUPGRADE is sent. Messages never carry the image, landmarks,
 * embedding, PID, UID, tokens or keys; [code] is safe to log.
 */
sealed class FaceAuthException(val code: String, message: String, cause: Throwable? = null) :
    Exception(message, cause) {

    class LivenessFailed : FaceAuthException("liveness_failed", "Liveness check failed")
    class ImageDecodeFailed : FaceAuthException("image_decode_failed", "Captured image could not be decoded")
    class LandmarksMissing : FaceAuthException("landmark_missing", "Landmark JSON missing or incomplete")
    class OpenCvNotLoaded : FaceAuthException("opencv_not_loaded", "OpenCV native library failed to load")
    class AlignmentFailed : FaceAuthException("alignment_failed", "Affine estimation returned no transform")
    class ModelKeysMissing : FaceAuthException("model_keys_missing", "Embedding model key/IV not stored; run DEVICEREGISTRATION")
    class ModelDecryptFailed(cause: Throwable) :
        FaceAuthException("model_decrypt_failed", "Embedding model decryption failed", cause)
    class ModelLoadFailed(cause: Throwable) :
        FaceAuthException("model_load_failed", "Embedding model asset unreadable or rejected by TFLite", cause)
    class ModelNotLoaded : FaceAuthException("model_not_loaded", "Embedding model not loaded; await FaceEmbedder.init()")
    class InvalidEmbedding(reason: String) : FaceAuthException("invalid_embedding", "Embedding invalid: $reason")
    class PidBuildFailed(cause: Throwable) : FaceAuthException("pid_build_failed", "PID encryption failed", cause)
}
