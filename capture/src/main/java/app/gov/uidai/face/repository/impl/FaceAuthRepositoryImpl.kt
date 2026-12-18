package app.gov.uidai.face.repository.impl

import android.os.Build
import android.util.Log
import app.gov.uidai.capture.BuildConfig
import app.gov.uidai.face.capture.ModelKeyStore
import app.gov.uidai.face.crypto.GatewayKeyStore
import app.gov.uidai.face.data.remote.GatewayCaller
import app.gov.uidai.face.data.remote.PlayIntegrityProvider
import app.gov.uidai.face.data.remote.network.DeviceIdProvider
import app.gov.uidai.face.data.remote.network.GatewayAction
import app.gov.uidai.face.model.FaceAuthResult
import app.gov.uidai.face.model.FaceRegistration
import app.gov.uidai.face.model.OtpSession
import app.gov.uidai.face.proto.Apicommon
import app.gov.uidai.face.proto.Apisecurityservice.DeviceVerifyRequestPayload
import app.gov.uidai.face.proto.Apisecurityservice.DeviceVerifyResponsePayload
import app.gov.uidai.face.proto.Apisecurityservice.NonceRequestPayload
import app.gov.uidai.face.proto.Apisecurityservice.NonceResponsePayload
import app.gov.uidai.face.proto.Apisecurityservice.SessionTokenRequestPayload
import app.gov.uidai.face.proto.Apisecurityservice.SessionTokenResponsePayload
import app.gov.uidai.face.proto.Apisecurityservice.TokenUpgradeRequestPayload
import app.gov.uidai.face.proto.Apisecurityservice.TokenUpgradeResponsePayload
import app.gov.uidai.face.repository.FaceAuthRepository
import app.gov.uidai.face.store.FaceSecureStore
import app.gov.uidai.registration.data.remote.network.ApiResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

class FaceAuthRepositoryImpl @Inject constructor(
    private val caller: GatewayCaller,
    private val keyStore: GatewayKeyStore,
    private val deviceIdProvider: DeviceIdProvider,
    private val store: FaceSecureStore,
    private val integrity: PlayIntegrityProvider,
    private val modelKeyStore: ModelKeyStore
) : FaceAuthRepository {

    // Mitra: one integrity token per journey, reused for DEVICEVERIFY and DEVICEREGISTRATION
    private var integrityToken: String? = null

    override var integrityError: String? = null
        private set

    override suspend fun nonce(): ApiResult<Unit> {
        integrityError = null
        integrityToken = null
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
        dbg("NONCE request", request)
        val result = caller.plain(GatewayAction.NONCE, request.toByteArray()) {
            NonceResponsePayload.parseFrom(it).also { raw -> dbg("NONCE result", raw) }
        }
        if (result is ApiResult.Error) dbg("NONCE result", result.describe())
        return when (result) {
            is ApiResult.Success -> {
                store.sut = result.data.sut
                store.nonce = result.data.nonce
                ApiResult.Success(Unit)
            }
            is ApiResult.Error -> result
        }
    }

    override suspend fun deviceVerify(uid: String, mobile: String): ApiResult<OtpSession> {
        val nonce = store.nonce ?: return ApiResult.Error("Call nonce() first")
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
        dbg("DEVICEVERIFY integrity", integrityStatus())
        dbg("DEVICEVERIFY request", payload)
        val result = caller.encrypted(GatewayAction.DEVICE_VERIFY, payload.toByteArray()) {
            DeviceVerifyResponsePayload.parseFrom(it).also { raw -> dbg("DEVICEVERIFY result", raw) }
        }
        if (result is ApiResult.Error) dbg("DEVICEVERIFY result", result.describe())
        return when (result) {
            is ApiResult.Success -> ApiResult.Success(OtpSession(txnId = result.data.txnId, status = result.data.status))
            is ApiResult.Error -> result
        }
    }

    override suspend fun deviceRegistration(
        uid: String,
        otp: String,
        otpTxnId: String
    ): ApiResult<FaceRegistration> {
        val nonce = store.nonce ?: return ApiResult.Error("Call nonce() first")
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
                .setOtpTxnId(otpTxnId)
                .build()
        }
        dbg("DEVICEREGISTRATION integrity", integrityStatus())
        dbg("DEVICEREGISTRATION request", payload)
        val result = caller.encrypted(GatewayAction.DEVICE_REGISTRATION, payload.toByteArray()) {
            SessionTokenResponsePayload.parseFrom(it).also { raw -> dbg("DEVICEREGISTRATION result", raw) }
        }
        if (result is ApiResult.Error) dbg("DEVICEREGISTRATION result", result.describe())
        return when (result) {
            is ApiResult.Success -> {
                val r = result.data
                store.sessionToken = r.sessionToken
                store.refreshToken = r.refreshToken
                store.modelDecryptionKey = r.modelDecryptionKey
                store.modelDecryptionIv = r.modelDecryptionIv
                // Where faceRdModule's CryptoUtils reads them to decrypt the liveness model.
                modelKeyStore.save(r.modelDecryptionKey, r.modelDecryptionIv)
                store.uid = uid
                integrityToken = null
                ApiResult.Success(
                    FaceRegistration(
                        hasModelKeys = r.modelDecryptionKey.isNotEmpty() && r.modelDecryptionIv.isNotEmpty()
                    )
                )
            }
            is ApiResult.Error -> result
        }
    }

    // No dbg() here: the payload carries the UID + PID and the response carries the L1 tokens.
    override suspend fun tokenUpgrade(uid: String, pidRequest: String): ApiResult<FaceAuthResult> {
        if (store.sessionToken.isNullOrEmpty()) return ApiResult.Error("No L0 sessionToken; run DEVICEREGISTRATION first")
        val payload = TokenUpgradeRequestPayload.newBuilder()
            .setPidRequest(pidRequest)
            .setDeviceId(deviceIdProvider.deviceId)
            .setUid(uid)
            .setIsMinor(false)   // Mitra hardcodes false (report F2); vid is not set
            .build()
        val result = caller.encrypted(GatewayAction.TOKEN_UPGRADE, payload.toByteArray()) {
            TokenUpgradeResponsePayload.parseFrom(it)
        }
        return when (result) {
            is ApiResult.Success -> {
                val r = result.data
                if (r.sessionToken.isEmpty() || r.refreshToken.isEmpty()) {
                    clearL1Tokens()
                    ApiResult.Error("TOKENUPGRADE response without L1 tokens")
                } else {
                    store.sessionTokenL1 = r.sessionToken
                    store.refreshTokenL1 = r.refreshToken
                    ApiResult.Success(FaceAuthResult(tokenType = r.tokenType))
                }
            }
            is ApiResult.Error -> {
                clearL1Tokens()
                result
            }
        }
    }

    private fun clearL1Tokens() {
        store.sessionTokenL1 = null
        store.refreshTokenL1 = null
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

    private fun integrityStatus(): String =
        if (integrityError == null) "REAL" else "DUMMY ($integrityError)"

    private fun ApiResult.Error.describe(): String =
        "message=$message\ncode=$code\nerrorData=$errorData"

    // DEBUG ONLY (staging diagnosis): prints UID / mobile / OTP / tokens / model keys in plaintext.
    private fun dbg(label: String, msg: Any?) {
        if (BuildConfig.DEBUG) Log.d("FaceGwPlain", "$label:\n$msg")
    }

    private companion object {
        const val FCM_FALLBACK = "default_token"   // we have no FCM in the SDK; Mitra's fallback value
        const val DUMMY_INTEGRITY = "dummy_play_integrity_token"
    }
}
