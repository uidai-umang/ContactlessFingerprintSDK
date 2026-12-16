package app.gov.uidai.face.config

data class FaceConfig(val staging: Boolean) {
    val baseUrl: String
        get() = if (staging) "https://pehchaanstage.uidai.gov.in:443/"
        else "https://operatormitra.uidai.gov.in:443/"

    val pidAppId: String
        get() = if (staging) "in.gov.uidai.facerd.nonprod" else "in.gov.uidai.facerd"

    companion object {
        const val X_VERSION = "a-1.3.8"
        const val PID_APP_VER = "1.3.2"
    }
}