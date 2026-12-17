package app.gov.uidai.face.session

import android.os.Build
import app.gov.uidai.face.capture.ModelKeyStore
import app.gov.uidai.face.crypto.GatewayKeyStore
import app.gov.uidai.face.network.DeviceIdProvider
import app.gov.uidai.face.network.GatewayAction
import app.gov.uidai.face.network.GatewayClient
import app.gov.uidai.face.network.GatewayResult
import app.gov.uidai.face.proto.Apicommon
import app.gov.uidai.face.proto.Apisecurityservice.DeviceVerifyRequestPayload
import app.gov.uidai.face.proto.Apisecurityservice.DeviceVerifyResponsePayload
import app.gov.uidai.face.proto.Apisecurityservice.NonceRequestPayload
import app.gov.uidai.face.proto.Apisecurityservice.NonceResponsePayload
import app.gov.uidai.face.proto.Apisecurityservice.SessionTokenRequestPayload
import app.gov.uidai.face.proto.Apisecurityservice.SessionTokenResponsePayload
import app.gov.uidai.face.store.FaceSecureStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FaceSessionRepository @Inject constructor(
    private val client: GatewayClient,
    private val keyStore: GatewayKeyStore,
    private val deviceIdProvider: DeviceIdProvider,
    private val store: FaceSecureStore,
    private val integrity: PlayIntegrityProvider,
    private val modelKeyStore: ModelKeyStore
) {
    // Mitra: one integrity token per journey, reused for DEVICEVERIFY and DEVICEREGISTRATION
    private var integrityToken: String? = null
    private var otpTxnId: String? = null

    var integrityError: String? = null
        private set

    suspend fun nonce(): GatewayResult<NonceResponsePayload> {
        integrityError = null
        integrityToken = null
        otpTxnId = null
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

    /** Triggers the OTP SMS to [mobile]. Start the SMS reader BEFORE calling this. */
    suspend fun deviceVerify(uid: String, mobile: String): GatewayResult<DeviceVerifyResponsePayload> {
        val nonce = store.nonce ?: error("Call nonce() first")
        val integrity = integrityToken(nonce)
        val payload = withContext(Dispatchers.IO) {
            DeviceVerifyRequestPayload.newBuilder()
                .setDeviceId(deviceIdProvider.deviceId)
                .setDeviceSSK(deviceSsk())
                .setFcmToken(FCM_FALLBACK)
                .setNonce(nonce)
                .setKeyAlg(Apicommon.KeyAlgorithm.RSA_OAEP)
                .setPublicKey(keyStore.publicKeyPem())
                .setTimestamp(System.currentTimeMillis().toString())
                .setUid(uid)
                .setVersionDetail("${Build.VERSION.SDK_INT}")
                .setPlayIntegrityResponse(integrity)
                .setDeviceOS(Apicommon.DeviceOS.ANDROID)
                .setMobileNumber(mobile)
                .build()
        }
        val result = client.encrypted(GatewayAction.DEVICE_VERIFY, payload.toByteArray()) {
            DeviceVerifyResponsePayload.parseFrom(it)
        }
        if (result is GatewayResult.Success) otpTxnId = result.value.txnId
        return result
    }

    /** = Mitra DEVICEREGISTRATION. Stores session tokens + model keys. */
    suspend fun deviceRegistration(uid: String, otp: String): GatewayResult<SessionTokenResponsePayload> {
        val nonce = store.nonce ?: error("Call nonce() first")
        val txn = otpTxnId ?: error("Call deviceVerify() first")
        val integrity = integrityToken(nonce)
        val payload = withContext(Dispatchers.IO) {
            SessionTokenRequestPayload.newBuilder()
                .setDeviceId(deviceIdProvider.deviceId)
                .setDeviceSSK(deviceSsk())
                .setFcmToken(FCM_FALLBACK)
                .setNonce(nonce)
                .setKeyAlg(Apicommon.KeyAlgorithm.RSA_OAEP)
                .setPublicKey(keyStore.publicKeyPem())
                .setTimestamp(System.currentTimeMillis().toString())
                .setUid(uid)
                .setVersionDetail("${Build.VERSION.SDK_INT}")
                .setPlayIntegrityResponse(integrity)
                .setDeviceOS(Apicommon.DeviceOS.ANDROID)
                .setIsMinor(false)
                .setOtp(otp)
                .setOtpTxnId(txn)
                .build()
        }
        val result = client.encrypted(GatewayAction.DEVICE_REGISTRATION, payload.toByteArray()) {
            SessionTokenResponsePayload.parseFrom(it)
        }
        if (result is GatewayResult.Success) {
            val r = result.value
            store.sessionToken = r.sessionToken
            store.refreshToken = r.refreshToken
            store.modelDecryptionKey = r.modelDecryptionKey
            store.modelDecryptionIv = r.modelDecryptionIv
            // Where faceRdModule's CryptoUtils reads them to decrypt the liveness model.
            modelKeyStore.save(r.modelDecryptionKey, r.modelDecryptionIv)
            store.uid = uid
            integrityToken = null
            otpTxnId = null
        }
        return result
    }

    private suspend fun integrityToken(nonce: String): String =
        integrityToken ?: try {
            integrity.token(nonce)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            integrityError = e.javaClass.simpleName + ": " + (e.message ?: "")
            DUMMY_INTEGRITY
        }.also { integrityToken = it }

    /** Mitra: "$journeyTxnId-$deviceId-$timestamp", fresh UUID on every read. */
    private fun deviceSsk(): String =
        "${UUID.randomUUID()}-${deviceIdProvider.deviceId}-${System.currentTimeMillis()}"

    private companion object {
        const val FCM_FALLBACK = "default_token"   // we have no FCM in the SDK; Mitra's fallback value
        const val DUMMY_INTEGRITY = "dummy_play_integrity_token"
    }
}