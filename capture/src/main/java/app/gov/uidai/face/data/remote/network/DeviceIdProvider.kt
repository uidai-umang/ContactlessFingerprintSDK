package app.gov.uidai.face.data.remote.network

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** = Mitra DeviceInfo.getDeviceId: ANDROID_ID left-padded with '0' to 16. */
@SuppressLint("HardwareIds")
@Singleton
class DeviceIdProvider @Inject constructor(@ApplicationContext private val context: Context) {
    val deviceId: String by lazy {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            .padStart(DEVICE_ID_LENGTH, '0')
    }

    private companion object { const val DEVICE_ID_LENGTH = 16 }
}