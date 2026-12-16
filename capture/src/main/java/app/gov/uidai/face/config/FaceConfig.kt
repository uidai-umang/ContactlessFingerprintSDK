package app.gov.uidai.face.config

data class FaceConfig(val staging: Boolean) {
    val baseUrl: String
        get() = if (staging) "https://pehchaanstage.uidai.gov.in:443/"
        else "https://operatormitra.uidai.gov.in:443/"

    val pidAppId: String
        get() = if (staging) "in.gov.uidai.facerd.nonprod" else "in.gov.uidai.facerd"

    val cloudProjectNumber: Long
        get() = if (staging) 375329058313L else 938530016987L

    companion object {
        const val X_VERSION = "a-1.3.8"
        const val PID_APP_VER = "1.3.2"
    }
}