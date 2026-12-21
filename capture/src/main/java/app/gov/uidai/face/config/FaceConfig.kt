package app.gov.uidai.face.config

/** Mitra gateway endpoints and constants. Used only by the parked gateway layer (see GatewayCaller). */
data class FaceConfig(val staging: Boolean) {
    val baseUrl: String
        get() = if (staging) "https://$STAGING_HOST:443/"
        else "https://operatormitra.uidai.gov.in:443/"

    val cloudProjectNumber: Long
        get() = if (staging) 375329058313L else 938530016987L

    companion object {
        const val STAGING_HOST = "pehchaanstage.uidai.gov.in"
        const val X_VERSION = "a-1.3.8"
    }
}
