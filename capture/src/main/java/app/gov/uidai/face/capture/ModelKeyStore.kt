package app.gov.uidai.face.capture

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import app.gov.uidai.face.config.FaceConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Writes the liveness-model key/IV where faceRdModule's CryptoUtils reads them:
 * EncryptedSharedPreferences "shared_preferences_secrets",
 * "SecretKey1/<flavor>/v<MODEL_APP_VERSION>" and "IVString1/v<MODEL_APP_VERSION>".
 */
@Singleton
class ModelKeyStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val config: FaceConfig
) {
    private val prefs: SharedPreferences by lazy {
        EncryptedSharedPreferences.create(
            context,
            FILE,
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private val keyAlias get() = "SecretKey1/${config.flavor}/v${FaceConfig.MODEL_APP_VERSION}"
    private val ivAlias get() = "IVString1/v${FaceConfig.MODEL_APP_VERSION}"

    fun save(key: String, iv: String) = prefs.edit(commit = true) {
        putString(keyAlias, key)
        putString(ivAlias, iv)
    }

    fun hasKeys(): Boolean =
        !prefs.getString(keyAlias, null).isNullOrEmpty() && !prefs.getString(ivAlias, null).isNullOrEmpty()

    private companion object { const val FILE = "shared_preferences_secrets" }
}
