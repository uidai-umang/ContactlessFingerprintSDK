package app.gov.uidai.face.data.remote

import android.util.Log
import app.gov.uidai.capture.BuildConfig
import app.gov.uidai.face.crypto.EnvelopeCipher
import app.gov.uidai.face.crypto.GatewayCrypto
import app.gov.uidai.face.data.remote.api.FaceGatewayApi
import app.gov.uidai.face.data.remote.network.GatewayAction
import app.gov.uidai.face.data.remote.network.GatewayError
import app.gov.uidai.face.data.remote.network.GatewayRequestFactory
import app.gov.uidai.face.data.remote.network.ProcessRequest
import app.gov.uidai.face.data.remote.network.ResponsePayload
import app.gov.uidai.registration.data.remote.network.ApiResult
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Parked (unused) until the PID-submission API is known. */
@Singleton
class GatewayCaller @Inject constructor(
    private val api: FaceGatewayApi,
    private val factory: GatewayRequestFactory,
    private val envelope: EnvelopeCipher
) {
    private val gson = Gson()

    /** NONCE: plaintext both ways. */
    suspend fun <T> plain(action: GatewayAction, body: ByteArray, parse: (ByteArray) -> T): ApiResult<T> =
        call(action, {
            dbg("$action cryptoTs=n/a (plain)")
            factory.plain(action, body)
        }) { payload ->
            parse(GatewayCrypto.unb64(payload.data ?: error("Empty payload.data")))
        }

    /** Every other action. */
    suspend fun <T> encrypted(action: GatewayAction, body: ByteArray, parse: (ByteArray) -> T): ApiResult<T> =
        call(action, {
            val cryptoTs = GatewayCrypto.cryptoTimestamp()
            dbg("$action cryptoTs=$cryptoTs")
            factory.encrypted(action, body, cryptoTs)
        }) { payload ->
            parse(
                envelope.open(
                    payload.data ?: error("Empty payload.data"),
                    payload.metadata ?: error("Empty payload.metadata")
                )
            )
        }

    private suspend fun <T> call(
        action: GatewayAction,
        build: () -> ProcessRequest,
        read: (ResponsePayload) -> T
    ): ApiResult<T> = withContext(Dispatchers.IO) {
        try {
            val response = api.process(build(), action)
            val payload = response.body()?.payload
            if (response.isSuccessful && payload != null) {
                ApiResult.Success(read(payload))
            } else {
                val errorBody = runCatching { response.errorBody()?.string() }.getOrNull()
                dbg("$action HTTP ${response.code()} error body:\n$errorBody")
                val parsed = runCatching {
                    gson.fromJson(errorBody, GatewayError::class.java)
                }.getOrNull()
                val requestId = response.headers()["X-Request-ID"] ?: response.raw().request.header("X-Request-ID")
                val error = (parsed ?: GatewayError(null, null, null, null)).copy(requestId = requestId)
                ApiResult.Error(
                    message = error.message ?: "HTTP ${response.code()}",
                    code = response.code(),
                    errorData = error
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            dbg("$action exception: $e")
            ApiResult.Error(message = e.message ?: e.javaClass.simpleName)
        }
    }

    // DEBUG ONLY (staging diagnosis): may contain tokens / identifiers.
    private fun dbg(msg: String) {
        if (BuildConfig.DEBUG) Log.d("FaceGwPlain", msg)
    }
}
