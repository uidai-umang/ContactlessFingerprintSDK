package app.gov.uidai.face.data.remote

import android.content.Context
import app.gov.uidai.face.config.FaceConfig
import app.gov.uidai.face.crypto.GatewayCrypto
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityTokenRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** = Mitra PlayIntegrityServiceImpl (classic API) + its Base64.DEFAULT re-encoding. */
@Singleton
class PlayIntegrityProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val config: FaceConfig
) {
    suspend fun token(nonce: String): String {
        val request = IntegrityTokenRequest.builder()
            .setNonce(nonce)
            .setCloudProjectNumber(config.cloudProjectNumber)
            .build()
        val raw = suspendCancellableCoroutine { cont ->
            IntegrityManagerFactory.create(context.applicationContext)
                .requestIntegrityToken(request)
                .addOnSuccessListener { cont.resume(it.token()) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
        return GatewayCrypto.b64Default(raw.toByteArray())
    }
}