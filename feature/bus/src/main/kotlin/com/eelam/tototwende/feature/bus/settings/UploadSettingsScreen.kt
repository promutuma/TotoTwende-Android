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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.Grow
import com.eelam.tototwende.core.designsystem.InlineNote
import com.eelam.tototwende.core.designsystem.KeyValueRow
import com.eelam.tototwende.core.designsystem.KioskButton
import com.eelam.tototwende.core.designsystem.KioskButtonStyle
import com.eelam.tototwende.core.designsystem.KioskIcon
import com.eelam.tototwende.core.designsystem.KioskScaffold
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.designsystem.StatusLevel
import com.eelam.tototwende.core.designsystem.textColor
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.ui.BusTopBar
import com.eelam.tototwende.feature.bus.ui.TwoPanes
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.eelam.tototwende.core.designsystem.R as DsR

private val enrolledTime = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm").withZone(ZoneId.of("Africa/Nairobi"))

/**
 * Field-test build only: enrols the tablet with a one-time code from the school
 * dashboard (POST /device/enrol); results then upload with the device token.
 */
@Composable
fun UploadSettingsScreen(
    onBack: () -> Unit,
    viewModel: UploadSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val enrolment = state.enrolment

    KioskScaffold(topBar = { BusTopBar(stringResource(R.string.upload_settings), onBack) }) {
        TwoPanes(
            modifier = Modifier.weight(1f),
            rightWidth = 380.dp,
            left = {
                KeyValueRow(
                    stringResource(R.string.kv_server),
                    if (enrolment != null) {
                        stringResource(R.string.enrolled_status, enrolledTime.format(Instant.ofEpochMilli(enrolment.atEpochMillis)))
                    } else {
                        stringResource(R.string.kv_server_not_set)
                    },
                    valueColor = if (enrolment != null) StatusLevel.OK.textColor() else StatusLevel.WARN.textColor(),
                    divider = enrolment != null,
                )
                if (enrolment != null) {
                    KeyValueRow(stringResource(R.string.kv_device_id), enrolment.deviceId, divider = false)
                }
                OutlinedTextField(
                    value = state.serverUrl,
                    onValueChange = viewModel::onUrlChange,
                    label = { Text(stringResource(R.string.label_server_url)) },
                    placeholder = { Text(stringResource(R.string.server_url_placeholder)) },
                    isError = state.urlError,
                    supportingText = if (state.urlError) ({ Text(stringResource(R.string.error_url)) }) else null,
                    singleLine = true,
                    enabled = !state.enrolling,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.code,
                    onValueChange = viewModel::onCodeChange,
                    label = { Text(stringResource(R.string.label_enrol_code)) },
                    placeholder = { Text(stringResource(R.string.enrol_code_placeholder)) },
                    isError = state.codeError,
                    supportingText = if (state.codeError) ({ Text(stringResource(R.string.error_enrol_code)) }) else null,
                    singleLine = true,
                    enabled = !state.enrolling,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        keyboardType = KeyboardType.Ascii,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.label,
                    onValueChange = viewModel::onLabelChange,
                    label = { Text(stringResource(R.string.label_tablet_name)) },
                    placeholder = { Text(stringResource(R.string.tablet_name_placeholder)) },
                    singleLine = true,
                    enabled = !state.enrolling,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                when (val message = state.message) {
                    EnrolMessage.Enrolled -> InlineNote(stringResource(R.string.enrolled_ok), StatusLevel.OK)
                    is EnrolMessage.InvalidCode -> InlineNote(invalidCodeText(message), StatusLevel.BAD)
                    EnrolMessage.TooManyTries -> InlineNote(stringResource(R.string.enrol_too_many), StatusLevel.WARN)
                    EnrolMessage.UpdateRequired -> InlineNote(stringResource(R.string.problem_update), StatusLevel.BAD)
                    is EnrolMessage.Failed -> InlineNote(stringResource(R.string.enrol_failed, message.reason), StatusLevel.BAD)
                    null -> if (state.enrolling) {
                        InlineNote(stringResource(R.string.enrol_running), null, icon = DsR.drawable.ms_sync)
                    }
                }
            },
            right = {
                KioskIcon(DsR.drawable.ms_dns, size = 40.dp, tint = BrandColors.Mint)
                Text(stringResource(R.string.settings_heading), fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                Text(stringResource(R.string.settings_intro), fontSize = 16.sp, color = KioskTokens.Muted)
                InlineNote(stringResource(R.string.settings_https_note), null, icon = DsR.drawable.ms_key)
                if (enrolment != null) InlineNote(stringResource(R.string.enrol_replaces_note), StatusLevel.WARN)
                Grow()
                KioskButton(
                    stringResource(if (enrolment != null) R.string.enrol_again else R.string.enrol),
                    viewModel::enrol,
                    Modifier.fillMaxWidth(),
                    icon = DsR.drawable.ms_verified,
                    style = KioskButtonStyle.GO,
                    big = true,
                    enabled = !state.enrolling,
                )
            },
        )
    }
}

/** The code was refused: the app's own words (translated). Another field: the server's line. */
@Composable
internal fun invalidCodeText(message: EnrolMessage.InvalidCode): String =
    message.otherField?.let { stringResource(R.string.enrol_invalid_other, it) } ?: stringResource(R.string.enrol_invalid_code)
