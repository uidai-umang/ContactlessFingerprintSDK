package app.gov.uidai.face.network

import app.gov.uidai.face.crypto.EnvelopeCipher
import app.gov.uidai.face.crypto.GatewayCrypto
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

sealed interface GatewayResult<out T> {
    data class Success<T>(val value: T) : GatewayResult<T>
    data class Failure(
        val httpCode: Int?,
        val error: GatewayError?,
        val cause: Throwable? = null,
        val requestId: String? = null
    ) : GatewayResult<Nothing>
}

@Singleton
class GatewayClient @Inject constructor(
    private val api: GatewayApi,
    private val factory: GatewayRequestFactory,
    private val envelope: EnvelopeCipher
) {
    private val gson = Gson()

    /** NONCE: plaintext both ways. */
    suspend fun <T> plain(action: GatewayAction, body: ByteArray, parse: (ByteArray) -> T): GatewayResult<T> =
        call(action, { factory.plain(action, body) }) { payload ->
            parse(GatewayCrypto.unb64(payload.data ?: error("Empty payload.data")))
        }

    /** Every other action. */
    suspend fun <T> encrypted(action: GatewayAction, body: ByteArray, parse: (ByteArray) -> T): GatewayResult<T> =
        call(action, { factory.encrypted(action, body) }) { payload ->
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
    ): GatewayResult<T> = withContext(Dispatchers.IO) {
        try {
            val response = api.process(build(), action)
            val payload = response.body()?.payload
            if (response.isSuccessful && payload != null) {
                GatewayResult.Success(read(payload))
            } else {
                val error = runCatching {
                    gson.fromJson(response.errorBody()?.string(), GatewayError::class.java)
                }.getOrNull()
                GatewayResult.Failure(
                    response.code(),
                    error,
                    requestId = response.headers()["X-Request-ID"] ?: response.raw().request.header("X-Request-ID")
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            GatewayResult.Failure(httpCode = null, error = null, cause = e)
        }
    }
}