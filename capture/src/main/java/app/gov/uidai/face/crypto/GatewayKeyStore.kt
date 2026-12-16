package app.gov.uidai.face.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GatewayKeyStore @Inject constructor() {

    private fun ks(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    fun hasKey(): Boolean = ks().containsAlias(ALIAS)

    // TODO confirm whether Mitra sets an attestation challenge.
    fun ensureKey(attestationChallenge: ByteArray? = null) {
        if (hasKey()) return
        try {
            generate(attestationChallenge, strongBox = true)
        } catch (e: StrongBoxUnavailableException) {
            generate(attestationChallenge, strongBox = false)
        }
    }

    private fun generate(challenge: ByteArray?, strongBox: Boolean) {
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT or
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
        )
            .setKeySize(2048)
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
            .setBlockModes(KeyProperties.BLOCK_MODE_ECB)
            .setIsStrongBoxBacked(strongBox)
            .apply { challenge?.let { setAttestationChallenge(it) } }
            .build()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, PROVIDER).run {
            initialize(spec)
            generateKeyPair()
        }
    }

    fun privateKey(): PrivateKey =
        ks().getKey(ALIAS, null) as? PrivateKey ?: error("Key $ALIAS missing")

    // TODO confirm Mitra CertificateUtils.getCertificate format (DER b64 vs PEM).
    fun leafCertificateB64(): String =
        GatewayCrypto.b64(ks().getCertificate(ALIAS)?.encoded ?: error("Key $ALIAS missing"))

    fun certificateChainB64(): List<String> =
        (ks().getCertificateChain(ALIAS) ?: error("Key $ALIAS missing")).map { GatewayCrypto.b64(it.encoded) }

    companion object {
        const val ALIAS = "aadhaarMitra"
        private const val PROVIDER = "AndroidKeyStore"
    }
}