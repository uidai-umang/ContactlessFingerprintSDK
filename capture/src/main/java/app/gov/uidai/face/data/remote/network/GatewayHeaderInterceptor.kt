package app.gov.uidai.face.data.remote.network

import app.gov.uidai.face.config.FaceConfig
import app.gov.uidai.face.crypto.GatewayCrypto
import app.gov.uidai.face.store.FaceSecureStore
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.UUID

class GatewayHeaderInterceptor(
    private val deviceIdProvider: DeviceIdProvider,
    private val store: FaceSecureStore
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val action = request.tag(GatewayAction::class.java)
            ?: throw IOException("Gateway call without @Tag GatewayAction")
        val deviceId = deviceIdProvider.deviceId

        val builder = request.newBuilder()
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Device-ID", deviceId)
            .header("X-Shard-Hint", shardHint(deviceId))
            .header("X-Version", FaceConfig.X_VERSION)
            .header("Date", System.currentTimeMillis().toString())

        val token = when (action.grant) {
            Grant.NONE -> null
            Grant.SUT -> store.sut
            Grant.SESSION -> store.sessionToken
            Grant.SESSION_L1 -> store.sessionTokenL1
            Grant.REFRESH_L1 -> store.refreshTokenL1
        }
        if (action.grant != Grant.NONE) {
            if (token.isNullOrEmpty()) throw IOException("No ${action.grant} token for ${action.value}")
            builder.header("Authorization", "Bearer $token")
        }
        return chain.proceed(builder.build())
    }

    private fun shardHint(deviceId: String): String =
        "%02x".format(GatewayCrypto.sha256(deviceId.toByteArray(Charsets.UTF_8))[0]).substring(0, 1)
}