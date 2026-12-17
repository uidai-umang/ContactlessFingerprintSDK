package app.gov.uidai.face.model

/** DEVICEVERIFY result: the OTP has been sent; [txnId] goes back with DEVICEREGISTRATION. */
data class OtpSession(val txnId: String, val status: String)
