package app.gov.uidai.face.sdk

import android.app.Activity
import android.content.Context
import app.gov.uidai.face.config.FaceAuthEnvironmentConfig
import app.gov.uidai.face.model.FaceAuthError
import com.google.gson.Gson
import com.uidai.faceauth.FaceAuthSDK
import com.uidai.faceauth.RegistrationRequestPayload
import com.uidai.faceauth.SDKState
import com.uidai.faceauth.auths.AuthError
import com.uidai.faceauth.auths.AuthParams
import com.uidai.faceauth.auths.AuthResult
import com.uidai.faceauth.auths.AuthenticationCallback
import com.uidai.faceauth.auths.CaptureProgress
import com.uidai.faceauth.auths.PidResult
import com.uidai.faceauth.helper.FaceAuthConfig
import com.uidai.faceauth.helper.InitializationProgressCallback
import com.uidai.faceauth.helper.SDKResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * [FaceAuthSdk] over UIDAI's FaceAuthSDK (com.uidai.faceauth:face-auth-sdk), callbacks turned into
 * suspend functions. Environment and AUA code come from [FaceAuthEnvironmentConfig].
 * Logs nothing: SDK payloads, PIDs and messages never leave this class except as return values.
 */
@Singleton
class UidaiFaceAuthSdk @Inject constructor(
    @ApplicationContext private val context: Context,
    private val config: FaceAuthEnvironmentConfig
) : FaceAuthSdk {

    private val faceAuthConfig: FaceAuthConfig by lazy {
        FaceAuthConfig.Builder().setEnvironment(config.sdkEnvironment).build()
    }
    private val gson = Gson()

    private val initMutex = Mutex()
    @Volatile private var ready = false

    // The SDK keeps the auth callback only in a WeakReference: hold it here until it completes.
    @Volatile private var activeCallback: AuthenticationCallback? = null

    override fun state(): SdkState =
        if (FaceAuthSDK.getState(context) == SDKState.NOT_REGISTERED) SdkState.NOT_REGISTERED
        else SdkState.READY

    override fun prefetch() = FaceAuthSDK.prefetchResources(context)

    override suspend fun initiateRegistration(): String = suspendCancellableCoroutine { cont ->
        val once = Once(cont)
        FaceAuthSDK.initiateDeviceRegistration(context, config.auaCode, faceAuthConfig) { result ->
            when (result) {
                is SDKResult.Success -> {
                    val payload = result.data as? RegistrationRequestPayload
                    if (payload != null) once.resume(RegistrationPayloadJson.encode(payload, gson))
                    else once.fail(FaceAuthError.Other(-1))
                }
                is SDKResult.Error -> once.fail(FaceAuthErrorMapper.fromRegistration(result.code))
            }
        }
    }

    override suspend fun completeRegistration(signedJson: String) = suspendCancellableCoroutine { cont ->
        val once = Once(cont)
        FaceAuthSDK.completeDeviceRegistration(context, signedJson) { result ->
            when (result) {
                is SDKResult.Success -> {
                    // New registration: the next init() must run again.
                    ready = false
                    once.resume(Unit)
                }
                is SDKResult.Error -> once.fail(FaceAuthErrorMapper.fromRegistration(result.code))
            }
        }
    }

    override fun clearRegistration() {
        FaceAuthSDK.clearRegistration(context)
        ready = false
    }

    override suspend fun init(onProgress: (String) -> Unit) = initMutex.withLock {
        if (ready) return@withLock
        suspendCancellableCoroutine { cont ->
            val once = Once(cont)
            FaceAuthSDK.init(
                context = context,
                packageId = context.packageName,
                serverCertificateBase64 = null,
                config = faceAuthConfig,
                onReady = { once.resume(Unit) },
                onError = { error: AuthError, code: Int, _: String? -> once.fail(FaceAuthErrorMapper.fromAuth(code, error)) },
                progressCallback = object : InitializationProgressCallback {
                    override fun onStatus(message: String) = onProgress(message)
                    override fun onDownloadStarted() {}
                    override fun onDownloadProgress(percentComplete: Int) {}
                    override fun onDownloadCompleted() {}
                    override fun onLibraryDownloadStarted(architecture: String) {}
                    override fun onLibraryDownloadProgress(percentComplete: Int, architecture: String) {}
                    override fun onLibraryDownloadCompleted(architecture: String) {}
                }
            )
        }
        ready = true
    }

    override suspend fun capturePid(activity: Activity, uid: String, txnId: String): PidBlock =
        withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { cont ->
                val once = Once(cont)
                val callback = object : AuthenticationCallback {
                    // PID-only mode: after capture the SDK builds the PID itself and calls onPIDReady.
                    // onReady only fires with generatePid = false, so no generatePidBlock() here.
                    override fun onSuccess(result: AuthResult.Success) {}
                    override fun onReady() {}
                    override fun onCaptureProgress(progress: CaptureProgress) {}

                    override fun onPIDReady(pidResult: PidResult) =
                        finish { once.resume(PidBlock(xml = pidResult.xml, json = pidResult.json)) }

                    override fun onFailure(error: AuthError, errorCode: Int, message: String) =
                        finish { once.fail(FaceAuthErrorMapper.fromAuth(errorCode, error)) }

                    override fun onCancelled() = finish { once.fail(FaceAuthError.Cancelled()) }

                    private fun finish(block: () -> Unit) {
                        if (activeCallback === this) activeCallback = null
                        block()
                    }
                }
                activeCallback = callback
                cont.invokeOnCancellation { if (activeCallback === callback) activeCallback = null }

                val params = AuthParams(
                    skipFaceMatching = true,
                    generatePid = true,
                    returnCapturedImage = false,
                    txnId = txnId,
                    uid = uid,
                    language = "en"
                )
                FaceAuthSDK.startAuthentication(activity, "", params, callback)
            }
        }

    /** Resumes [cont] at most once: SDK callbacks are not documented as single-shot. */
    private class Once<T>(private val cont: CancellableContinuation<T>) {
        private val done = AtomicBoolean(false)
        fun resume(value: T) { if (done.compareAndSet(false, true)) cont.resume(value) }
        fun fail(error: FaceAuthError) { if (done.compareAndSet(false, true)) cont.resumeWithException(error) }
    }
}
