package app.gov.uidai.face.config

/** Debug-only: the fixed OTP the staging gateway accepts. The release source set has no value. */
internal object StagingOtp {
    val CODE: String? = "123456"
}
