package com.eelam.tototwende.feature.parent.signin

import androidx.compose.foundation.background
import com.eelam.tototwende.core.network.demo.DemoServer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.feature.parent.R
import com.eelam.tototwende.feature.parent.data.PhoneNumbers
import com.eelam.tototwende.feature.parent.ui.ErrorNote
import com.eelam.tototwende.feature.parent.ui.ParentScaffold

/**
 * Welcome and phone, then the one-time code (mockups P2, P3). The SMS ends with the app
 * hash, so the SMS Retriever API fills the code in without any SMS permission; the field
 * also offers Android's one-time-code autofill.
 */
@Composable
fun SignInScreen(onBack: (() -> Unit)?, onSignedIn: () -> Unit, viewModel: SignInViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onSignedIn() }
    val back = when {
        state.step == SignInStep.CODE && !state.reverify -> viewModel::changeNumber
        else -> onBack
    }
    ParentScaffold(
        title = stringResource(if (state.step == SignInStep.PHONE) R.string.signin_title else R.string.signin_code_title),
        onBack = back,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (state.step) {
                SignInStep.PHONE -> PhoneStep(state, viewModel)
                SignInStep.CODE -> CodeStep(state, viewModel)
            }
        }
    }
}

@Composable
private fun PhoneStep(state: SignInUiState, viewModel: SignInViewModel) {
    Text(stringResource(R.string.signin_welcome), style = MaterialTheme.typography.headlineSmall, fontFamily = Poppins, fontWeight = FontWeight.SemiBold)
    Text(stringResource(R.string.signin_phone_body), style = MaterialTheme.typography.bodyLarge)
    OutlinedTextField(
        value = state.phoneInput,
        onValueChange = viewModel::onPhone,
        label = { Text(stringResource(R.string.signin_phone_label)) },
        placeholder = { Text("0712 345 678") },
        isError = state.error == SignInError.PHONE_INVALID,
        supportingText = { Text(stringResource(if (state.error == SignInError.PHONE_INVALID) R.string.signin_phone_invalid else R.string.signin_phone_help)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { viewModel.requestCode() }),
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.PhoneNumber },
    )
    if (state.debug) {
        OutlinedTextField(
            value = state.server,
            onValueChange = viewModel::onServer,
            label = { Text(stringResource(R.string.signin_debug_server)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (state.demo) DemoHint(stringResource(R.string.signin_demo_phone))
    state.error?.takeIf { it != SignInError.PHONE_INVALID }?.let { ErrorNote(errorText(it)) }
    Button(onClick = viewModel::requestCode, enabled = !state.busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Text(stringResource(if (state.busy) R.string.signin_sending else R.string.signin_send_code))
    }
    Text(stringResource(R.string.signin_sms_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CodeStep(state: SignInUiState, viewModel: SignInViewModel) {
    if (state.reverify) {
        Text(stringResource(R.string.signin_reverify_body), style = MaterialTheme.typography.bodyLarge)
    }
    Text(
        stringResource(R.string.signin_code_sent, state.phone?.let(PhoneNumbers::mask).orEmpty()),
        style = MaterialTheme.typography.bodyLarge,
    )
    SmsCodeAutofill(key = state.codesSent, enabled = !state.demo, onCode = viewModel::onCode)
    OutlinedTextField(
        value = state.code,
        onValueChange = viewModel::onCode,
        label = { Text(stringResource(R.string.signin_code_label)) },
        isError = state.error == SignInError.CODE_WRONG || state.error == SignInError.CODE_EXPIRED,
        singleLine = true,
        enabled = !state.busy,
        textStyle = TextStyle(fontSize = 32.sp, letterSpacing = 10.sp, textAlign = TextAlign.Center, fontFamily = Poppins),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.SmsOtpCode },
    )
    if (state.demo) DemoHint(stringResource(R.string.signin_demo_code, DemoServer.OTP))
    state.error?.let { ErrorNote(errorText(it)) }
    if (state.busy) Text(stringResource(R.string.signin_checking), style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(8.dp))
    if (state.resendIn > 0) {
        Text(
            stringResource(R.string.signin_resend_in, state.resendIn),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        TextButton(onClick = viewModel::requestCode, enabled = !state.busy) { Text(stringResource(R.string.signin_resend)) }
    }
    if (!state.reverify) {
        TextButton(onClick = viewModel::changeNumber) { Text(stringResource(R.string.signin_change_number)) }
    }
}

@Composable
private fun errorText(error: SignInError) = stringResource(
    when (error) {
        SignInError.PHONE_INVALID -> R.string.signin_phone_invalid
        SignInError.CODE_WRONG -> R.string.signin_code_wrong
        SignInError.CODE_EXPIRED -> R.string.signin_code_expired
        SignInError.TOO_MANY -> R.string.signin_too_many
        SignInError.UPDATE_REQUIRED -> R.string.error_update_required
        SignInError.OFFLINE -> R.string.error_offline
        SignInError.SERVER -> R.string.error_server
    },
)

/** Demo only: what to type, in the demo's amber. */
@Composable
private fun DemoHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = androidx.compose.ui.graphics.Color(0xFF8A5A00),
        modifier = Modifier
            .fillMaxWidth()
            .background(androidx.compose.ui.graphics.Color(0xFFFFF3D6), androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
            .padding(12.dp),
    )
}
