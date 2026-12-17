package app.gov.uidai.face.data.remote.network

enum class Grant { NONE, SUT, SESSION, SESSION_L1, REFRESH_L1 }

enum class GatewayAction(val value: String, val grant: Grant) {
    NONCE("NONCE", Grant.NONE),
    DEVICE_VERIFY("DEVICEVERIFY", Grant.SUT),
    DEVICE_REGISTRATION("DEVICEREGISTRATION", Grant.SUT),
    TOKEN_UPGRADE("TOKENUPGRADE", Grant.SESSION),
    FACE_RD_TELEMETRY("FACERDTELEMETRY", Grant.SESSION),
    CREATE_PID("CREATEPID", Grant.SESSION_L1),
    AUTH_REFRESH("REFRESHTOKEN", Grant.REFRESH_L1)
}