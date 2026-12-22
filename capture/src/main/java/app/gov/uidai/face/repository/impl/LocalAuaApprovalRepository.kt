package app.gov.uidai.face.repository.impl

import app.gov.uidai.face.config.FaceAuthEnvironmentConfig
import app.gov.uidai.face.model.FaceAuthError
import app.gov.uidai.face.model.toApiError
import app.gov.uidai.face.repository.AuaApprovalRepository
import app.gov.uidai.face.sdk.RegistrationPayloadJson
import app.gov.uidai.registration.data.remote.network.ApiResult
import com.google.gson.Gson
import com.uidai.faceauth.network.models.RegistrationApprovalBlock
import com.uidai.faceauth.network.models.RegistrationApprovalDevice
import com.uidai.faceauth.network.models.RegistrationApprovalKeyInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.inject.Inject

/**
 * TEMPORARY: the AUA approval signed on the phone with [FaceAuthEnvironmentConfig.auaPrivateKey]
 * (local.properties, both build types). UIDAI's guidance is that the AUA private key never ships
 * in the app; it must move to the UIDAI AUA service before release. Swapping is one binding in
 * FaceBindingModule: bind an API-backed AuaApprovalRepository (NotConfiguredAuaApprovalRepository
 * is the placeholder) and delete this class.
 *
 * Port of the UIDAI sample's MainActivity signJson / verifyDeviceSignature / signJsonPayload /
 * sha256Base64: same approval fields, Gson serialisation, SHA256withRSA, RS256, SHA-256 hash and
 * final JSON. Unlike the sample, a failed device signature check stops here (nothing is signed),
 * and nothing is logged.
 */
class LocalAuaApprovalRepository @Inject constructor(
    private val config: FaceAuthEnvironmentConfig
) : AuaApprovalRepository {

    override suspend fun approve(payloadJson: String): ApiResult<String> = withContext(Dispatchers.Default) {
        try {
            ApiResult.Success(signJson(payloadJson))
        } catch (e: FaceAuthError) {
            e.toApiError()
        }
    }

    /** sample signJson(). Throws [FaceAuthError] only. */
    internal fun signJson(payloadJson: String): String {
        val privateKeyB64 = config.auaPrivateKey
        if (privateKeyB64.isBlank()) throw FaceAuthError.AuaKeyNotConfigured()

        val gson = Gson()
        val payload = try {
            RegistrationPayloadJson.decode(payloadJson, gson)
        } catch (e: Exception) {
            throw FaceAuthError.ApprovalSigningFailed()
        }
        if (!verifyDeviceSignature(payload, gson)) throw FaceAuthError.DeviceSignatureInvalid()

        try {
            val registrationInfo = payload.registrationBlock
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
            val base64Hash = sha256Base64(approvalJson.toByteArray(StandardCharsets.UTF_8))
            val signatureValue = signJsonPayload(approvalJson, privateKeyB64)

            val finalResponse = mapOf(
                "ver" to "1.0",
                "txn" to payload.txnId,
                "approval" to approvalBlock,
                "signature" to mapOf(
                    "signedRef" to approvalBlock.id,
                    "algo" to "RS256",
                    "hash" to mapOf(
                        "algo" to "SHA-256",
                        "value" to base64Hash
                    ),
                    "value" to signatureValue
                )
            )
            return gson.toJson(finalResponse)
        } catch (e: Exception) {
            // Missing payload fields (null in a non-null SDK model) or an unusable key.
            throw FaceAuthError.ApprovalSigningFailed()
        }
    }

    /** sample verifyDeviceSignature(): the device's signature over Gson(registrationBlock), key from keyInfo.mc. */
    private fun verifyDeviceSignature(payload: RegistrationPayloadJson.Decoded, gson: Gson): Boolean = try {
        val registrationBlock = payload.registrationBlock

        val publicKeyBytes = Base64.getDecoder().decode(registrationBlock.keyInfo.mc)
        val keySpec = X509EncodedKeySpec(publicKeyBytes)

        val rawAlgo = registrationBlock.keyInfo.keyAlgo
        val keyAlgo = when {
            rawAlgo.contains("RSA", ignoreCase = true) -> "RSA"
            rawAlgo.contains("EC", ignoreCase = true) -> "EC"
            else -> "RSA" // "Unknown" and anything else
        }

        val publicKey = KeyFactory.getInstance(keyAlgo).generatePublic(keySpec)
        val dataToVerify = gson.toJson(registrationBlock)

        val sigAlgo = if (payload.signatureAlgo == "RS256" || keyAlgo == "RSA") "SHA256withRSA" else "SHA256withECDSA"

        val verifier = Signature.getInstance(sigAlgo)
        verifier.initVerify(publicKey)
        verifier.update(dataToVerify.toByteArray(StandardCharsets.UTF_8))
        verifier.verify(Base64.getDecoder().decode(payload.signatureValue))
    } catch (e: Exception) {
        false
    }

    /** sample signJsonPayload(): SHA256withRSA over [json] with the PKCS#8 key; the decoded key bytes are zeroed after use. */
    private fun signJsonPayload(json: String, privateKeyB64: String): String {
        val privateKeyBytes = Base64.getDecoder().decode(privateKeyB64)
        try {
            val privateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(privateKeyBytes))
            val sig = Signature.getInstance("SHA256withRSA")
            sig.initSign(privateKey)
            sig.update(json.toByteArray(StandardCharsets.UTF_8))
            return Base64.getEncoder().encodeToString(sig.sign())
        } finally {
            privateKeyBytes.fill(0)
        }
    }

    /** sample sha256Base64(). */
    private fun sha256Base64(input: ByteArray): String =
        Base64.getEncoder().encodeToString(MessageDigest.getInstance(HASH_ALGORITHM).digest(input))

    private companion object {
        const val HASH_ALGORITHM = "SHA-256"
    }
}
