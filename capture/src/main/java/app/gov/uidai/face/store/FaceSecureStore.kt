package app.gov.uidai.face.store

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

@Singleton
class FaceSecureStore @Inject constructor(@ApplicationContext context: Context) {

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        FILE,
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    var sut: String? by pref("sut")
    var nonce: String? by pref("nonce")
    var sessionToken: String? by pref("sessionToken")
    var refreshToken: String? by pref("refreshToken")
    var sessionTokenL1: String? by pref("sessionTokenL1")
    var refreshTokenL1: String? by pref("refreshTokenL1")
    var modelDecryptionKey: String? by pref("modelDecryptionKey")
    var modelDecryptionIv: String? by pref("modelDecryptionIv")
    var uid: String? by pref("uid")

    val isRegistered: Boolean get() = sessionToken != null && modelDecryptionKey != null

    fun clear() = prefs.edit { clear() }

    private fun pref(key: String) = object : ReadWriteProperty<Any, String?> {
        override fun getValue(thisRef: Any, property: KProperty<*>): String? = prefs.getString(key, null)
        override fun setValue(thisRef: Any, property: KProperty<*>, value: String?) =
            prefs.edit { if (value == null) remove(key) else putString(key, value) }
    }

    private companion object { const val FILE = "face_gateway_secure" }
}