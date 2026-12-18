package app.gov.uidai.face.embedding

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import app.gov.uidai.face.capture.ModelKeyStore
import app.gov.uidai.face.model.FaceAuthException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.opencv.core.Core
import org.opencv.core.Mat
import org.tensorflow.lite.Interpreter
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt
import org.opencv.android.Utils as CvUtils

/**
 * Port of Mitra embedding/core FaceNetLite + Embedding.getEmbeddingForFaceCroppedImage.
 * Unlike Mitra (report F3), the model is loaded by a suspend [init] the caller awaits, and a
 * missing model / OpenCV or a NaN / all-zero output is a typed error, never a silent result.
 */
@Singleton
class FaceEmbedder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelKeyStore: ModelKeyStore,
    private val openCv: OpenCvLoader
) {
    // Guards init and inference: Interpreter and inputBuffer are not thread-safe.
    private val mutex = Mutex()
    private var interpreter: Interpreter? = null
    private var inputBuffer: FloatBuffer? = null

    /** Loads OpenCV and decrypts + loads the model once. Throws [FaceAuthException]. */
    suspend fun init() = mutex.withLock {
        if (interpreter != null) return@withLock
        withContext(Dispatchers.Default) {
            openCv.ensureLoaded()
            val options = Interpreter.Options().apply {
                setNumThreads(4)
                setAllowBufferHandleOutput(true)
                @Suppress("DEPRECATION")
                setAllowFp16PrecisionForFp32(true)
            }
            val model = loadModel()
            inputBuffer = ByteBuffer.allocateDirect(INPUT * INPUT * 4 * 3).order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            interpreter = try {
                Interpreter(model, options)
            } catch (e: IllegalArgumentException) {
                throw FaceAuthException.ModelLoadFailed(e)
            }
        }
    }

    /** 300x300 aligned face -> L2-normalised 512 floats (original + flipped, averaged). */
    suspend fun embed(alignedFace: Bitmap): FloatArray = mutex.withLock {
        val interp = interpreter ?: throw FaceAuthException.ModelNotLoaded()
        val buffer = inputBuffer ?: throw FaceAuthException.ModelNotLoaded()
        if (!openCv.isLoaded) throw FaceAuthException.OpenCvNotLoaded()
        withContext(Dispatchers.Default) {
            val image = resize(alignedFace, INPUT, INPUT)
            val flipped = flipHorizontal(image)
            val arr0 = run(interp, buffer, image)
            val arr1 = run(interp, buffer, flipped)
            if (image !== alignedFace) image.recycle()
            flipped.recycle()

            val avg = FloatArray(SIZE) { (arr0[it] + arr1[it]) / 2 }
            var norm = 0.0
            for (x in avg) norm += (x * x).toDouble()
            norm = sqrt(norm)
            if (norm == 0.0 || norm.isNaN()) throw FaceAuthException.InvalidEmbedding("zero or NaN norm")
            for (i in avg.indices) avg[i] = (avg[i] / norm).toFloat()
            if (avg.any { it.isNaN() }) throw FaceAuthException.InvalidEmbedding("NaN after normalisation")
            avg
        }
    }

    /** = FaceNetLite.getEmbeddings, plus output checks. */
    private fun run(interp: Interpreter, buffer: FloatBuffer, processBM: Bitmap): FloatArray {
        val bitmap = Bitmap.createBitmap(INPUT, INPUT, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawBitmap(processBM, null, Rect(0, 0, INPUT, INPUT), null)
        val intValues = IntArray(INPUT * INPUT)
        val values = FloatArray(INPUT * INPUT * 3)
        bitmap.getPixels(intValues, 0, INPUT, 0, 0, INPUT, INPUT)
        bitmap.recycle()
        for (i in intValues.indices) {
            val p = intValues[i]
            values[i * 3 + 2] = (p and 0xFF).toFloat()
            values[i * 3 + 1] = (p shr 8 and 0xFF).toFloat()
            values[i * 3] = (p shr 16 and 0xFF).toFloat()
        }
        buffer.rewind()
        for (v in values) buffer.put((v / 255.0f - 0.5f) / 0.5f)
        buffer.flip()
        val embedding = Array(1) { FloatArray(SIZE) }
        interp.run(buffer, embedding)
        val out = embedding[0]
        if (out.any { it.isNaN() }) throw FaceAuthException.InvalidEmbedding("model output contains NaN")
        if (out.all { it == 0f }) throw FaceAuthException.InvalidEmbedding("model output is all zeros")
        return out
    }

    /** = Embedding.flipHorizontal (OpenCV Core.flip around the y axis). */
    private fun flipHorizontal(faceCroppedBitmap: Bitmap): Bitmap {
        val srcMat = Mat()
        val srcBmp32 = faceCroppedBitmap.copy(Bitmap.Config.ARGB_8888, true)
        CvUtils.bitmapToMat(srcBmp32, srcMat)
        val destMat = Mat()
        Core.flip(srcMat, destMat, 1)
        val destBmp32 = Bitmap.createBitmap(INPUT, INPUT, Bitmap.Config.ARGB_8888)
        CvUtils.matToBitmap(destMat, destBmp32)
        srcBmp32.recycle()
        srcMat.release()
        destMat.release()
        return destBmp32
    }

    /** = Embedding.resize (aspect-preserving createScaledBitmap). */
    private fun resize(image: Bitmap, maxWidth: Int, maxHeight: Int): Bitmap {
        val ratioBitmap = image.width.toFloat() / image.height.toFloat()
        val ratioMax = maxWidth.toFloat() / maxHeight.toFloat()
        var finalWidth = maxWidth
        var finalHeight = maxHeight
        if (ratioMax > ratioBitmap) {
            finalWidth = (maxHeight.toFloat() * ratioBitmap).toInt()
        } else {
            finalHeight = (maxWidth.toFloat() / ratioBitmap).toInt()
        }
        return Bitmap.createScaledBitmap(image, finalWidth, finalHeight, true)
    }

    /** = CryptoUtils.loadModelFile: AES/GCM/NoPadding, 128-bit tag, IV from ModelKeyStore. */
    private fun loadModel(): ByteBuffer {
        val (key, iv) = modelKeyStore.read() ?: throw FaceAuthException.ModelKeysMissing()
        try {
            val encrypted = try {
                context.assets.open(MODEL_FILE).use { it.readBytes() }
            } catch (e: IOException) {
                throw FaceAuthException.ModelLoadFailed(e)
            }
            val plain = try {
                Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
                    doFinal(encrypted)
                }
            } catch (e: GeneralSecurityException) {
                throw FaceAuthException.ModelDecryptFailed(e)
            } catch (e: OutOfMemoryError) {
                throw FaceAuthException.ModelDecryptFailed(e)
            }
            try {
                return ByteBuffer.allocateDirect(plain.size).order(ByteOrder.nativeOrder()).apply {
                    put(plain)
                    rewind()
                }
            } finally {
                plain.fill(0)
            }
        } finally {
            key.fill(0)
            iv.fill(0)
        }
    }

    private companion object {
        const val MODEL_FILE = "embedding_model_v002.txt"
        const val INPUT = 112
        const val SIZE = 512
    }
}
