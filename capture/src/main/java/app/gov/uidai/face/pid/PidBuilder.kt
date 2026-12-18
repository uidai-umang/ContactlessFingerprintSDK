package app.gov.uidai.face.pid

import app.gov.uidai.face.crypto.EmbeddingEncoder
import app.gov.uidai.face.crypto.GatewayCrypto
import app.gov.uidai.face.crypto.PidCipher
import com.google.gson.Gson
import java.util.UUID

/**
 * Port of Mitra FaceAuthViewModel.generateCreatePidRequest + CaptureRequestHandler (report §6).
 * Pure JVM. ONE timestamp drives everything: FaceData.timestamp, IV (last 12 bytes), AAD (last
 * 16), the 19-byte prefix on data, and the hmac (no prefix). Output is Base64.DEFAULT, as Mitra.
 */
class PidBuilder(private val cipher: PidCipher) {

    // Mitra uses a default Gson(): HTML-escaping on ('=' is written as a backslash-u003d escape),
    // nulls dropped. PidBuilderTest pins this against Mitra's real output.
    private val gson = Gson()

    fun build(
        embedding: FloatArray,
        header: PidHeader,
        staging: Boolean,
        txnId: String = UUID.randomUUID().toString(),
        ts: String = GatewayCrypto.cryptoTimestamp()
    ): String {
        val faceData = FaceData(timeStamp = ts, embedding = EmbeddingEncoder.encode(embedding))
        val sealed = cipher.seal(gson.toJson(faceData).toByteArray(Charsets.UTF_8), ts)
        val request = CaptureRdRequest(
            header = header,
            pidOptions = pidOptions(staging, txnId),
            sKey = Skey(sealed.ci, sealed.sKey),
            hmac = sealed.hmac,
            data = Data(RESPONSE_TYPE_JSON, sealed.data)
        )
        return GatewayCrypto.b64Default(gson.toJson(request).toByteArray(Charsets.UTF_8))
    }

    companion object {
        const val RESPONSE_TYPE_JSON = "J"
        const val DEVICE_OS = "Android"

        /** = generateFaceRDRequest() XML, parsed, then opts.pType = 3, opts.pCount = 1. */
        fun pidOptions(staging: Boolean, txnId: String) = PidOptions(
            ver = "1.0",
            env = if (staging) "S" else "P",
            opts = Opts(pCount = 1, pType = 3),
            custOpts = CustOpts(
                listOf(
                    NameValue("txnId", txnId),
                    NameValue("purpose", "auth"),
                    NameValue("language", "en"),
                    NameValue("cameraUsage", "B"),
                    NameValue("auaCode", "000"),
                    NameValue("auaName", "UIDAI")
                )
            )
        )
    }
}
