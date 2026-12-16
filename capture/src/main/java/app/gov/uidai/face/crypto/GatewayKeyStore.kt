package app.gov.uidai.face.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.Calendar
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import javax.security.auth.x500.X500Principal

@Singleton
class GatewayKeyStore @Inject constructor() {

    private fun ks(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    fun hasKey(): Boolean = ks().containsAlias(ALIAS)

    /** Call off the main thread (StrongBox keygen is slow). */
    fun ensureKey() {
        if (hasKey()) return
        try {
            generate(strongBox = true)
        } catch (e: StrongBoxUnavailableException) {
            generate(strongBox = false)
        }
    }

    private fun generate(strongBox: Boolean) {
        val now = Date()
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT or KeyProperties.PURPOSE_SIGN
        )
            .setKeySize(2048)
            .setBlockModes(KeyProperties.BLOCK_MODE_ECB)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setCertificateSubject(X500Principal("CN=$ALIAS"))
            .setCertificateSerialNumber(BigInteger.ONE)
            .setCertificateNotBefore(now)
            .setCertificateNotAfter(Calendar.getInstance().apply { add(Calendar.YEAR, 1) }.time)
            .setAttestationChallenge(ATTESTATION_CHALLENGE.toByteArray())
            .setIsStrongBoxBacked(strongBox)
            .build()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, PROVIDER).run {
            initialize(spec)
            generateKeyPair()
        }
    }

    fun privateKey(): PrivateKey =
        ks().getKey(ALIAS, null) as? PrivateKey ?: error("Key $ALIAS missing")

    /** header.certificate */
    fun headerCertificate(): String {
        val cert = ks().getCertificate(ALIAS) as? X509Certificate ?: error("Key $ALIAS missing")
        return GatewayCrypto.headerCertificate(cert.publicKey as RSAPublicKey)
    }

    /** NONCE certificateChain */
    fun certificateChain(): String {
        val chain = ks().getCertificateChain(ALIAS) ?: error("Key $ALIAS missing")
        return GatewayCrypto.certificateChain(chain.map { it as X509Certificate })
    }

    /** DEVICEVERIFY / DEVICEREGISTRATION publicKey = Base64.DEFAULT( PEM of leaf cert ). */
    fun publicKeyPem(): String {
        val cert = ks().getCertificate(ALIAS) as? X509Certificate ?: error("Key $ALIAS missing")
        return GatewayCrypto.b64Default(GatewayCrypto.pem(cert).toByteArray())
    }

    companion object {
        const val ALIAS = "aadhaarMitra"
        private const val PROVIDER = "AndroidKeyStore"
        private const val ATTESTATION_CHALLENGE = "This is Genuine mAadhaar"
    }
}