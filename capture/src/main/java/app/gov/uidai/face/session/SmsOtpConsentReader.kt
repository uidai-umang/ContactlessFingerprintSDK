package app.gov.uidai.face.session

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.os.BundleCompat
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status

/**
 * SMS User Consent: works without our app hash in the SMS (the gateway SMS carries Mitra's hash).
 * Construct in onCreate (it registers an ActivityResult launcher).
 */
class SmsOtpConsentReader(
    private val activity: ComponentActivity,
    private val onOtp: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private var receiver: BroadcastReceiver? = null

    private val consentLauncher =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) {
                onError("SMS consent denied")
                return@registerForActivityResult
            }
            val message = result.data?.getStringExtra(SmsRetriever.EXTRA_SMS_MESSAGE)
            val otp = message?.let { OTP_REGEX.find(it)?.value }
            if (otp != null) onOtp(otp) else onError("OTP not found in SMS")
        }

    fun start() {
        stop()
        receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != SmsRetriever.SMS_RETRIEVED_ACTION) return
                val extras = intent.extras ?: return
                val status = BundleCompat.getParcelable(extras, SmsRetriever.EXTRA_STATUS, Status::class.java)
                when (status?.statusCode) {
                    CommonStatusCodes.SUCCESS -> {
                        val consent = BundleCompat.getParcelable(
                            extras, SmsRetriever.EXTRA_CONSENT_INTENT, Intent::class.java
                        )
                        if (consent != null) consentLauncher.launch(consent) else onError("No consent intent")
                    }
                    CommonStatusCodes.TIMEOUT -> onError("OTP SMS timed out")
                }
                stop()
            }
        }
        ContextCompat.registerReceiver(
            activity,
            receiver,
            IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION),
            SmsRetriever.SEND_PERMISSION,
            null,
            ContextCompat.RECEIVER_EXPORTED
        )
        SmsRetriever.getClient(activity).startSmsUserConsent(null)
    }

    fun stop() {
        receiver?.let { runCatching { activity.unregisterReceiver(it) } }
        receiver = null
    }

    private companion object {
        val OTP_REGEX = Regex("\\b\\d{4,6}\\b")
    }
}