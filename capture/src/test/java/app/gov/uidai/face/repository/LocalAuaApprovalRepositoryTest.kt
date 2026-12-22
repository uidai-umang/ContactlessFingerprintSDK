package app.gov.uidai.face.repository

import app.gov.uidai.face.config.FaceAuthEnvironmentConfig
import app.gov.uidai.face.repository.impl.LocalAuaApprovalRepository
import app.gov.uidai.face.sdk.RegistrationPayloadJson
import app.gov.uidai.face.usecase.errorCode
import app.gov.uidai.registration.data.remote.network.ApiResult
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.uidai.faceauth.RegistrationRequestPayload
import com.uidai.faceauth.helper.Environment
import com.uidai.faceauth.network.models.Hash
import com.uidai.faceauth.network.models.RegistrationApprovalBlock
import com.uidai.faceauth.network.models.RegistrationApprovalDevice
import com.uidai.faceauth.network.models.RegistrationApprovalKeyInfo
import com.uidai.faceauth.network.models.RegistrationBlock
import com.uidai.faceauth.network.models.RegistrationDevice
import com.uidai.faceauth.network.models.RegistrationKeyInfo
import com.uidai.faceauth.network.models.SignatureObject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.util.Base64

class LocalAuaApprovalRepositoryTest {

    private val auaKeys = rsaKeyPair()
    private val deviceKeys = rsaKeyPair()
    private val b64 = Base64.getEncoder()

    private val block = RegistrationBlock(
        id = "req-001",
        ts = "2026-12-22T10:30:05",
        device = RegistrationDevice(
            dpId = "uidai_face_sdk_stg_l1",
            dc = "a1b2c3d4e5f60718",
            auacode = "uidai_face_sdk_stg_l1",
            mi = "Pixel 8",
            idHash = "c2hhMjU2LW9mLWRldmljZS1pZA==",
            rdsId = "in.gov.uidai.contactlessfingersdk_sita",
            rdsVer = "1.0",
            appPackageName = "in.gov.uidai.contactlessfingersdk_sita"
        ),
        keyInfo = RegistrationKeyInfo(
            mc = b64.encodeToString(deviceKeys.public.encoded),
            keyAlgo = "RSA",
            aChain = listOf("Y2VydC0x", "Y2VydC0y")
        ),
        appCertHash = "QUJDREVGMDEyMzQ1Njc4OQ==",
        uidaiNonce = "bm9uY2UtMzItYnl0ZXMtYmFzZTY0LWVuY29kZWQ=",
        auaApprovalHash = null,
        auaApproval = null
    )

    private fun payloadJson(deviceSignature: String = deviceSign(Gson().toJson(block))): String =
        RegistrationPayloadJson.encode(
            RegistrationRequestPayload(
                "1.0",
                "txn-002",
                block,
                SignatureObject("req-001", "RS256", Hash("SHA-256", "unused"), deviceSignature)
            )
        )

    private fun repository(key: String = b64.encodeToString(auaKeys.private.encoded)) =
        LocalAuaApprovalRepository(FaceAuthEnvironmentConfig(Environment.STAGING, "uidai_face_sdk_stg_l1", key))

    @Test fun approvalSignatureVerifiesWithTheAuaPublicKey() = runBlocking {
        val result = repository().approve(payloadJson())

        val root = JsonParser.parseString((result as ApiResult.Success).data).asJsonObject
        val approvalJson = Gson().toJson(root.getAsJsonObject("approval"))
        val signature = root.getAsJsonObject("signature")

        val verifier = Signature.getInstance("SHA256withRSA")
        verifier.initVerify(auaKeys.public)
        verifier.update(approvalJson.toByteArray(StandardCharsets.UTF_8))
        assertTrue(verifier.verify(Base64.getDecoder().decode(signature.get("value").asString)))
        assertEquals(
            b64.encodeToString(MessageDigest.getInstance("SHA-256").digest(approvalJson.toByteArray(StandardCharsets.UTF_8))),
            signature.getAsJsonObject("hash").get("value").asString
        )
    }

    @Test fun outputMatchesTheSampleSignJsonExactly() = runBlocking {
        val result = repository().approve(payloadJson())

        // RSA PKCS#1 v1.5 signatures are deterministic, so the whole string must match.
        assertEquals(sampleSignJson(block, "txn-002", auaKeys.private), (result as ApiResult.Success).data)
    }

    @Test fun outputHasTheSampleShape() = runBlocking {
        val result = repository().approve(payloadJson())

        val root = JsonParser.parseString((result as ApiResult.Success).data).asJsonObject
        assertEquals(listOf("ver", "txn", "approval", "signature"), root.keys())
        assertEquals("1.0", root.get("ver").asString)
        assertEquals("txn-002", root.get("txn").asString)

        val approval = root.getAsJsonObject("approval")
        assertEquals(listOf("id", "ts", "device", "keyInfo", "appCertHash", "uidaiNonce"), approval.keys())
        assertEquals(
            listOf("dpId", "dc", "auacode", "mi", "idHash", "rdsId", "rdsVer", "appPackageName"),
            approval.getAsJsonObject("device").keys()
        )
        assertEquals(listOf("mc", "keyAlgo", "aChain"), approval.getAsJsonObject("keyInfo").keys())
        assertEquals(block.uidaiNonce, approval.get("uidaiNonce").asString)

        val signature = root.getAsJsonObject("signature")
        assertEquals(listOf("signedRef", "algo", "hash", "value"), signature.keys())
        assertEquals("req-001", signature.get("signedRef").asString)
        assertEquals("RS256", signature.get("algo").asString)
        assertEquals("SHA-256", signature.getAsJsonObject("hash").get("algo").asString)
    }

    @Test fun badDeviceSignatureIsRejected() = runBlocking {
        val tampered = payloadJson(deviceSignature = deviceSign("{\"id\":\"something-else\"}"))

        val result = repository().approve(tampered)

        assertEquals("DEVICE_SIGNATURE_INVALID", result.errorCode())
    }

    @Test fun deviceSignatureFromAnotherKeyIsRejected() = runBlocking {
        val otherKey = rsaKeyPair().private
        val forged = payloadJson(deviceSignature = sign(Gson().toJson(block), otherKey))

        val result = repository().approve(forged)

        assertEquals("DEVICE_SIGNATURE_INVALID", result.errorCode())
    }

    @Test fun emptyKeyIsAuaKeyNotConfigured() = runBlocking {
        assertEquals("AUA_KEY_NOT_CONFIGURED", repository(key = "").approve(payloadJson()).errorCode())
        assertEquals("AUA_KEY_NOT_CONFIGURED", repository(key = "  ").approve(payloadJson()).errorCode())
    }

    @Test fun malformedPayloadIsATypedError() = runBlocking {
        assertEquals("APPROVAL_SIGNING_FAILED", repository().approve("not json").errorCode())
    }

    @Test fun unusableKeyIsATypedError() = runBlocking {
        val result = repository(key = b64.encodeToString("not a pkcs8 key".toByteArray())).approve(payloadJson())

        assertEquals("APPROVAL_SIGNING_FAILED", result.errorCode())
    }

    @Test fun configToStringHidesTheKey() {
        val key = b64.encodeToString(auaKeys.private.encoded)

        assertTrue(key !in FaceAuthEnvironmentConfig(Environment.STAGING, "code", key).toString())
    }

    private fun deviceSign(data: String) = sign(data, deviceKeys.private)

    private fun sign(data: String, key: PrivateKey): String {
        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(key)
        sig.update(data.toByteArray(StandardCharsets.UTF_8))
        return b64.encodeToString(sig.sign())
    }

    private fun JsonObject.keys() = entrySet().map { it.key }

    private companion object {
        fun rsaKeyPair(): KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.genKeyPair()

        /** Reference: the UIDAI sample MainActivity's signJson / signJsonPayload / sha256Base64, android.util.Base64 -> java.util.Base64. */
        fun sampleSignJson(registrationInfo: RegistrationBlock, txnId: String, privateKey: PrivateKey): String {
            val gson = Gson()
            val approvalBlock = RegistrationApprovalBlock(
                id = registrationInfo.id,
                ts = registrationInfo.ts,
                device = RegistrationApprovalDevice(
                    dpId = registrationInfo.device.dpId,
                    dc = registrationInfo.device.dc,
                    auacode = registrationInfo.device.auacode,
                    mi = registrationInfo.device.mi,
                    idHash = registrationInfo.device.idHash,
                    rdsId = registrationInfo.device.rdsId,
                    rdsVer = registrationInfo.device.rdsVer,
                    appPackageName = registrationInfo.device.appPackageName
                ),
                keyInfo = RegistrationApprovalKeyInfo(
                    mc = registrationInfo.keyInfo.mc,
                    keyAlgo = registrationInfo.keyInfo.keyAlgo,
                    aChain = registrationInfo.keyInfo.aChain
                ),
                appCertHash = registrationInfo.appCertHash,
                uidaiNonce = registrationInfo.uidaiNonce
            )
            val approvalJson = gson.toJson(approvalBlock)
            val base64Hash = Base64.getEncoder().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(approvalJson.toByteArray(StandardCharsets.UTF_8))
            )
            val sig = Signature.getInstance("SHA256withRSA")
            sig.initSign(privateKey)
            sig.update(approvalJson.toByteArray(StandardCharsets.UTF_8))
            val signatureValue = Base64.getEncoder().encodeToString(sig.sign())

            val finalResponse = mapOf(
                "ver" to "1.0",
                "txn" to txnId,
                "approval" to approvalBlock,
                "signature" to mapOf(
                    "signedRef" to approvalBlock.id,
                    "algo" to "RS256",
                    "hash" to mapOf("algo" to "SHA-256", "value" to base64Hash),
                    "value" to signatureValue
                )
            )
            return gson.toJson(finalResponse)
        }
    }
}
