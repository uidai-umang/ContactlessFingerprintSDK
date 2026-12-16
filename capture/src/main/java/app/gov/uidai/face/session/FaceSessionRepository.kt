package app.gov.uidai.face.session

import app.gov.uidai.face.crypto.GatewayKeyStore
import app.gov.uidai.face.network.DeviceIdProvider
import app.gov.uidai.face.network.GatewayAction
import app.gov.uidai.face.network.GatewayClient
import app.gov.uidai.face.network.GatewayResult
import app.gov.uidai.face.proto.Apicommon
import app.gov.uidai.face.proto.Apisecurityservice.NonceRequestPayload
import app.gov.uidai.face.proto.Apisecurityservice.NonceResponsePayload
import app.gov.uidai.face.store.FaceSecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FaceSessionRepository @Inject constructor(
    private val client: GatewayClient,
    private val keyStore: GatewayKeyStore,
    private val deviceIdProvider: DeviceIdProvider,
    private val store: FaceSecureStore
) {

    suspend fun nonce(): GatewayResult<NonceResponsePayload> {
        val request = withContext(Dispatchers.IO) {
            keyStore.ensureKey()
            NonceRequestPayload.newBuilder()
                .setDeviceId(deviceIdProvider.deviceId)
                .setTimestamp(System.currentTimeMillis().toString())
                .setDeviceOS(Apicommon.DeviceOS.ANDROID)
                .setCertificateChain(keyStore.certificateChain())
                .setWantVmn(true)
                .build()
        }
        val result = client.plain(GatewayAction.NONCE, request.toByteArray()) {
            NonceResponsePayload.parseFrom(it)
        }
        if (result is GatewayResult.Success) {
            store.sut = result.value.sut
            store.nonce = result.value.nonce
        }
        return result
    }
}