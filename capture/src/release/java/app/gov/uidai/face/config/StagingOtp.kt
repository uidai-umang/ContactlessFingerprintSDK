package app.gov.uidai.face.config

/** Release builds never auto-submit an OTP; see the debug source set. */
internal object StagingOtp {
    val CODE: String? = null
}
