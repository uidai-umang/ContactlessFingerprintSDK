package app.gov.uidai.face.sdk

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.uidai.faceauth.RegistrationRequestPayload
import com.uidai.faceauth.network.models.RegistrationBlock

/**
 * JSON form of the SDK's RegistrationRequestPayload, as the AUA receives it:
 * `{"ver", "txnId", "registrationBlock", "signature": {"signedRef", "algo", "hash": {"algo", "value"}, "value"}}`.
 *
 * Built by hand because the payload class's own fields are obfuscated (Gson would write a/b/c/d).
 * registrationBlock goes through Gson with the SDK model's @SerializedName fields, so
 * `Gson().toJson(decode(json).registrationBlock)` is byte-for-byte the string the device signed.
 */
object RegistrationPayloadJson {

    class Decoded(
        val txnId: String,
        val registrationBlock: RegistrationBlock,
        val signatureAlgo: String?,
        val signatureValue: String
    )

    fun encode(payload: RegistrationRequestPayload, gson: Gson = Gson()): String {
        val signature = payload.signature
        return gson.toJson(JsonObject().apply {
            addProperty("ver", payload.ver)
            addProperty("txnId", payload.txnId)
            add("registrationBlock", gson.toJsonTree(payload.registrationBlock))
            add("signature", JsonObject().apply {
                addProperty("signedRef", signature.signedRef)
                addProperty("algo", signature.algo)
                add("hash", JsonObject().apply {
                    addProperty("algo", signature.hash?.algo)
                    addProperty("value", signature.hash?.value)
                })
                addProperty("value", signature.value)
            })
        })
    }

    /** Throws (IllegalStateException, JsonParseException, ...) on malformed input. */
    fun decode(json: String, gson: Gson = Gson()): Decoded {
        val root = JsonParser.parseString(json).asJsonObject
        val signature = root.getAsJsonObject("signature")
        return Decoded(
            txnId = root.get("txnId").asString,
            registrationBlock = gson.fromJson(root.get("registrationBlock"), RegistrationBlock::class.java)
                ?: error("registrationBlock missing"),
            signatureAlgo = signature.get("algo")?.takeUnless { it.isJsonNull }?.asString,
            signatureValue = signature.get("value").asString
        )
    }
}
