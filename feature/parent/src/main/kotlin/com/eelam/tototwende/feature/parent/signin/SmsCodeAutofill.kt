package com.eelam.tototwende.feature.parent.signin

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.os.BundleCompat
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status

/**
 * Listens for the sign-in SMS with the SMS Retriever API (notes 07 §3.1) and passes the
 * code on. No SMS permission: Play services hands over only an SMS that ends with this
 * app's 11-character hash, for 5 minutes after [key] changes (each code sent). Without
 * Play services, or if the SMS has no hash, the parent types the code as before.
 */
@Composable
internal fun SmsCodeAutofill(key: Any, enabled: Boolean, onCode: (String) -> Unit) {
    val context = LocalContext.current
    val latest by rememberUpdatedState(onCode)
    DisposableEffect(key, enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action != SmsRetriever.SMS_RETRIEVED_ACTION) return
                val extras = intent.extras ?: return
                val status = BundleCompat.getParcelable(extras, SmsRetriever.EXTRA_STATUS, Status::class.java) ?: return
                if (status.statusCode != CommonStatusCodes.SUCCESS) return
                extras.getString(SmsRetriever.EXTRA_SMS_MESSAGE)?.let(SmsCode::extract)?.let(latest)
            }
        }
        val registered = runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION),
                SmsRetriever.SEND_PERMISSION,
                null,
                ContextCompat.RECEIVER_EXPORTED,
            )
            SmsRetriever.getClient(context).startSmsRetriever()
        }.isSuccess
        onDispose { if (registered) runCatching { context.unregisterReceiver(receiver) } }
    }
}

/** Finds the 6-digit code in the sign-in SMS. */
internal object SmsCode {
    private val hashLine = Regex("^[A-Za-z0-9+/]{11}$")
    private val code = Regex("(?<![0-9])([0-9]{6})(?![0-9])")

    /** The first 6-digit number, ignoring the app-hash line at the end (it may hold digits). */
    fun extract(message: String): String? {
        val lines = message.trim().lines().map { it.trim() }
        val body = if (lines.size > 1 && hashLine.matches(lines.last())) lines.dropLast(1) else lines
        return body.firstNotNullOfOrNull { code.find(it)?.groupValues?.get(1) }
    }
}
