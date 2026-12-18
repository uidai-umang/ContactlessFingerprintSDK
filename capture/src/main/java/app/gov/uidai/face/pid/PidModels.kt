package app.gov.uidai.face.pid

import com.google.gson.annotations.SerializedName

// Gson mirrors of Mitra models/createpid. Field ORDER and names are the wire format (Gson emits
// declaration order and drops nulls), so keep them exactly as in Mitra's Java classes.

/** = CaptureRdRequest.java (constructor-set flags hardcoded as in Mitra). */
class CaptureRdRequest(
    @SerializedName("header") val header: PidHeader,
    @SerializedName("pidOptions") val pidOptions: PidOptions,
    @SerializedName("sKey") val sKey: Skey,
    @SerializedName("hmac") val hmac: String,
    @SerializedName("data") val data: Data,
    @SerializedName("isOAEPEnabled") val isOAEPEnabled: Boolean = true,
    @SerializedName("captureMetaInfo") val captureMetaInfo: String = "auditData",
    val checkForLiveness: Boolean = false,
    val computeEmbedding: Boolean = false,
    val audit: Boolean = false,
    val livenessCheckPassed: Boolean = true
)

/** = HeaderInfo.java */
class PidHeader(
    @SerializedName("appId") val appId: String,
    @SerializedName("appVer") val appVer: String,
    @SerializedName("deviceId") val deviceId: String,
    @SerializedName("deviceOs") val deviceOs: String,
    @SerializedName("deviceOsVer") val deviceOsVer: String
)

/** = PidOptions.java as parsed from generateFaceRDRequest()'s XML (CaptureRequest adds no fields). */
class PidOptions(
    val ver: String,
    val env: String,
    val opts: Opts,
    val demo: String? = null,
    val custOpts: CustOpts,
    val bioData: Any? = null
)

/** = Opts.java. Empty XML int attributes parse to 0 (verified with Mitra's Jackson 2.15.2). */
class Opts(
    val fCount: Int = 0,
    val fType: Int = 0,
    val iCount: Int = 0,
    val iType: Int = 0,
    val pCount: Int,
    val pType: Int,
    val format: Int = 0,
    val pidVer: String = "2.0",
    val timeout: Int = 0,
    val otp: String = "",
    val wadh: String = "",
    val posh: String = ""
)

/** = CustOpts.java */
class CustOpts(@SerializedName("param") val nameValues: List<NameValue>)

/** = NameValue.java */
class NameValue(val name: String, val value: String)

/** = Skey.java */
class Skey(@SerializedName("ci") val ci: String, @SerializedName("value") val value: String)

/** = Data.java */
class Data(@SerializedName("type") val type: String, @SerializedName("value") val value: String)

/** = FaceData.java. images / rawImage are never set in the onboarding flow, so Gson drops them. */
class FaceData(
    @SerializedName("timestamp") val timeStamp: String,
    @SerializedName("images") val images: List<String>? = null,
    @SerializedName("embedding") val embedding: String?,
    @SerializedName("rawImage") val rawImage: String? = null
)
