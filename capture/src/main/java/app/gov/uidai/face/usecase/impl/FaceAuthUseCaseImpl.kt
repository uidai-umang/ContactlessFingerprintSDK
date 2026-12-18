package app.gov.uidai.face.usecase.impl

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import app.gov.uidai.face.capture.FaceCaptureResult
import app.gov.uidai.face.config.FaceConfig
import app.gov.uidai.face.crypto.PidCipher
import app.gov.uidai.face.data.remote.network.DeviceIdProvider
import app.gov.uidai.face.embedding.FaceAligner
import app.gov.uidai.face.embedding.FaceEmbedder
import app.gov.uidai.face.embedding.FaceLandmarks
import app.gov.uidai.face.model.FaceAuthException
import app.gov.uidai.face.model.FaceAuthResult
import app.gov.uidai.face.pid.PidBuilder
import app.gov.uidai.face.pid.PidHeader
import app.gov.uidai.face.repository.FaceAuthRepository
import app.gov.uidai.face.usecase.FaceAuthUseCase
import app.gov.uidai.registration.data.remote.network.ApiResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

class FaceAuthUseCaseImpl @Inject constructor(
    private val aligner: FaceAligner,
    private val embedder: FaceEmbedder,
    pidCipher: PidCipher,
    private val config: FaceConfig,
    private val deviceIdProvider: DeviceIdProvider,
    private val repository: FaceAuthRepository
) : FaceAuthUseCase {

    private val pidBuilder = PidBuilder(pidCipher)

    override suspend fun authenticate(
        uid: String,
        capture: FaceCaptureResult.Captured
    ): ApiResult<FaceAuthResult> {
        if (!UID_REGEX.matches(uid)) return ApiResult.Error("UID must be 12 digits")
        val pid = try {
            buildPid(capture)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FaceAuthException) {
            return ApiResult.Error(e.message.orEmpty(), errorData = e)
        } catch (e: Exception) {
            // Class name only: messages from lower layers are not vetted for sensitive data.
            return ApiResult.Error("Face auth failed: ${e.javaClass.simpleName}")
        }
        return repository.tokenUpgrade(uid, pid)
    }

    private suspend fun buildPid(capture: FaceCaptureResult.Captured): String {
        if (capture.livenessFailed) throw FaceAuthException.LivenessFailed()
        embedder.init()
        return withContext(Dispatchers.Default) {
            val landmarks = FaceLandmarks.parse(capture.landmarkJson) ?: throw FaceAuthException.LandmarksMissing()
            val image = decodeImage(capture.imageBase64)
            val aligned = try {
                aligner.align(image, landmarks)
            } finally {
                image.recycle()
            }
            val embedding = try {
                embedder.embed(aligned)
            } finally {
                aligned.recycle()
            }
            try {
                pidBuilder.build(embedding, header(), config.staging)
            } catch (e: Exception) {
                throw FaceAuthException.PidBuildFailed(e)
            } finally {
                embedding.fill(0f)
            }
        }
    }

    /** = Mitra processFaceImage: Base64.DEFAULT decode, then BitmapFactory. */
    private fun decodeImage(imageBase64: String): Bitmap {
        val bytes = try {
            Base64.decode(imageBase64, Base64.DEFAULT)
        } catch (e: IllegalArgumentException) {
            throw FaceAuthException.ImageDecodeFailed()
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw FaceAuthException.ImageDecodeFailed()
    }

    /** = Mitra HeaderInfo: appId per flavor, appVer "1.3.2" (report F5), padded ANDROID_ID, SDK_INT. */
    private fun header() = PidHeader(
        appId = config.pidAppId,
        appVer = FaceConfig.PID_APP_VER,
        deviceId = deviceIdProvider.deviceId,
        deviceOs = PidBuilder.DEVICE_OS,
        deviceOsVer = "${Build.VERSION.SDK_INT}"
    )

    private companion object {
        val UID_REGEX = Regex("\\d{12}")
    }
}
