package app.gov.uidai.registration.data.remote.network

import app.gov.uidai.registration.data.remote.api.Urls
import okhttp3.Interceptor
import okhttp3.Request

/**
 * Requests whose body must never be logged or persisted by the debug inspectors
 * (HttpLoggingInterceptor prints bodies to logcat, Chucker stores them in its database).
 * Today: POST /clf/v1/participants, whose body carries the face-auth reference ID.
 */
object SensitiveRequests {

    private val PARTICIPANTS_PATH = "/" + Urls.PARTICIPANTS

    fun isSensitive(method: String, encodedPath: String): Boolean =
        method.equals("POST", ignoreCase = true) && encodedPath.trimEnd('/').endsWith(PARTICIPANTS_PATH)

    fun isSensitive(request: Request): Boolean = isSensitive(request.method, request.url.encodedPath)

    /** Runs [delegate] for every request except sensitive ones, which go straight through. */
    fun skipFor(delegate: Interceptor): Interceptor = Interceptor { chain ->
        if (isSensitive(chain.request())) chain.proceed(chain.request()) else delegate.intercept(chain)
    }
}
