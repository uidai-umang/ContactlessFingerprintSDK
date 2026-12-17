package app.gov.uidai.face.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.os.BundleCompat
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status

/** Handle from [rememberSmsOtpConsent]. Call [start] BEFORE the request that sends the OTP SMS. */
@Stable
class SmsOtpConsent internal constructor() {
    // 0 = not listening; every start() bumps it so the receiver is re-registered (as the old start() did).
    internal var session by mutableIntStateOf(0)
        private set
    private var lastSession = 0

    fun start() {
        session = ++lastSession
    }

    fun stop() {
        session = 0
    }
}

/**
 * SMS User Consent: works without our app hash in the SMS (the gateway SMS carries Mitra's hash).
 * The receiver lives only while listening and is unregistered when this leaves composition.
 */
@Composable
fun rememberSmsOtpConsent(onOtp: (String) -> Unit, onError: (String) -> Unit): SmsOtpConsent {
    val context = LocalContext.current
    val currentOnOtp by rememberUpdatedState(onOtp)
    val currentOnError by rememberUpdatedState(onError)
    val consent = remember { SmsOtpConsent() }

    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            currentOnError("SMS consent denied")
            return@rememberLauncherForActivityResult
        }
        val message = result.data?.getStringExtra(SmsRetriever.EXTRA_SMS_MESSAGE)
        val otp = message?.let { OTP_REGEX.find(it)?.value }
        if (otp != null) currentOnOtp(otp) else currentOnError("OTP not found in SMS")
    }

    DisposableEffect(context, consent.session) {
        if (consent.session == 0) return@DisposableEffect onDispose { }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != SmsRetriever.SMS_RETRIEVED_ACTION) return
                val extras = intent.extras ?: return
                val status = BundleCompat.getParcelable(extras, SmsRetriever.EXTRA_STATUS, Status::class.java)
                when (status?.statusCode) {
                    CommonStatusCodes.SUCCESS -> {
                        val consentIntent = BundleCompat.getParcelable(
                            extras, SmsRetriever.EXTRA_CONSENT_INTENT, Intent::class.java
                        )
                        if (consentIntent != null) consentLauncher.launch(consentIntent)
                        else currentOnError("No consent intent")
                    }
                    CommonStatusCodes.TIMEOUT -> currentOnError("OTP SMS timed out")
                }
                consent.stop()
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION),
            SmsRetriever.SEND_PERMISSION,
            null,
            ContextCompat.RECEIVER_EXPORTED
        )
        SmsRetriever.getClient(context).startSmsUserConsent(null)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return consent
}

private val OTP_REGEX = Regex("\\b\\d{4,6}\\b")
