package com.eelam.tototwende.feature.bus.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.Grow
import com.eelam.tototwende.core.designsystem.InlineNote
import com.eelam.tototwende.core.designsystem.KioskButton
import com.eelam.tototwende.core.designsystem.KioskButtonStyle
import com.eelam.tototwende.core.designsystem.KioskIcon
import com.eelam.tototwende.core.designsystem.KioskScaffold
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.designsystem.StatusLevel
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.ui.BusTopBar
import com.eelam.tototwende.feature.bus.ui.TwoPanes
import com.eelam.tototwende.core.designsystem.R as DsR

/** Field-test build only: where results upload to (notes §12 Phase 0 upload endpoint). */
@Composable
fun UploadSettingsScreen(
    onBack: () -> Unit,
    viewModel: UploadSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    KioskScaffold(topBar = { BusTopBar(stringResource(R.string.upload_settings), onBack) }) {
        TwoPanes(
            modifier = Modifier.weight(1f),
            rightWidth = 380.dp,
            left = {
                OutlinedTextField(
                    value = state.serverUrl,
                    onValueChange = viewModel::onUrlChange,
                    label = { Text(stringResource(R.string.label_server_url)) },
                    placeholder = { Text(stringResource(R.string.server_url_placeholder)) },
                    isError = state.urlError,
                    supportingText = if (state.urlError) ({ Text(stringResource(R.string.error_url)) }) else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.token,
                    onValueChange = viewModel::onTokenChange,
                    label = { Text(stringResource(R.string.label_upload_token)) },
                    isError = state.tokenError,
                    supportingText = if (state.tokenError) ({ Text(stringResource(R.string.error_required)) }) else null,
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.saved) InlineNote(stringResource(R.string.settings_saved), StatusLevel.OK)
            },
            right = {
                KioskIcon(DsR.drawable.ms_dns, size = 40.dp, tint = BrandColors.Mint)
                Text(stringResource(R.string.settings_heading), fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                Text(stringResource(R.string.settings_intro), fontSize = 16.sp, color = KioskTokens.Muted)
                InlineNote(stringResource(R.string.settings_https_note), null, icon = DsR.drawable.ms_key)
                Grow()
                KioskButton(
                    stringResource(R.string.save),
                    viewModel::save,
                    Modifier.fillMaxWidth(),
                    icon = DsR.drawable.ms_save,
                    style = KioskButtonStyle.GO,
                    big = true,
                )
            },
        )
    }
}
