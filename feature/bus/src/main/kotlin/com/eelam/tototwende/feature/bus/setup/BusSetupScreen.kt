package com.eelam.tototwende.feature.bus.setup

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eelam.tototwende.core.designsystem.BigStatusIcon
import com.eelam.tototwende.core.designsystem.CheckItem
import com.eelam.tototwende.core.designsystem.Grow
import com.eelam.tototwende.core.designsystem.InlineNote
import com.eelam.tototwende.core.designsystem.KioskButton
import com.eelam.tototwende.core.designsystem.KioskButtonStyle
import com.eelam.tototwende.core.designsystem.KioskScaffold
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.PanelLabel
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.designsystem.StatPill
import com.eelam.tototwende.core.designsystem.StatusLevel
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.feature.bus.settings.EnrolMessage
import com.eelam.tototwende.feature.bus.settings.invalidCodeText
import com.eelam.tototwende.feature.bus.ui.BusTopBar
import com.eelam.tototwende.feature.bus.ui.TwoPanes
import com.eelam.tototwende.core.designsystem.R as DsR

/**
 * The "School bus tablet" procedure from the chooser (notes 07 §1.2, mockups T0/T1):
 * device check, then the enrolment code and a coordinator PIN for the field tools.
 */
@Composable
fun BusSetupScreen(onCancel: () -> Unit, onEnrolled: () -> Unit, viewModel: BusSetupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onEnrolled() }
    LifecycleResumeEffect(Unit) {
        viewModel.refreshCheck()
        onPauseOrDispose { }
    }
    when (state.step) {
        SetupStep.CHECK -> CheckStep(state, viewModel, onCancel)
        SetupStep.ENROL -> EnrolStep(state, viewModel)
    }
}

@Composable
private fun CheckStep(state: BusSetupUiState, viewModel: BusSetupViewModel, onCancel: () -> Unit) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { viewModel.refreshCheck() }
    val c = state.check
    KioskScaffold(
        topBar = {
            BusTopBar(stringResource(R.string.setup_title), onBack = onCancel) {
                StatPill(stringResource(R.string.setup_step_check), DsR.drawable.ms_checklist)
            }
        },
    ) {
        TwoPanes(
            modifier = Modifier.weight(1f),
            left = {
                BigStatusIcon(
                    if (state.ready) StatusLevel.OK else StatusLevel.BAD,
                    if (state.ready) DsR.drawable.ms_verified else DsR.drawable.ms_error,
                )
                Text(
                    stringResource(if (state.ready) R.string.setup_check_ok else R.string.setup_check_bad),
                    fontFamily = Poppins,
                    fontWeight = FontWeight.Bold,
                    fontSize = 30.sp,
                )
                Text(stringResource(R.string.setup_check_body), fontSize = 18.sp, color = KioskTokens.Muted)
                Grow()
                if (state.ready) {
                    KioskButton(
                        stringResource(R.string.setup_next),
                        viewModel::toEnrol,
                        Modifier.fillMaxWidth(),
                        trailingIcon = DsR.drawable.ms_arrow_forward,
                        style = KioskButtonStyle.GO,
                        big = true,
                    )
                } else {
                    KioskButton(
                        stringResource(R.string.check_again),
                        viewModel::refreshCheck,
                        Modifier.fillMaxWidth(),
                        icon = DsR.drawable.ms_refresh,
                        style = KioskButtonStyle.GO,
                        big = true,
                    )
                    if (state.debug || state.demo) {
                        KioskButton(stringResource(R.string.setup_debug_continue), viewModel::toEnrol, Modifier.fillMaxWidth())
                    }
                    KioskButton(stringResource(R.string.setup_back_to_chooser), onCancel, Modifier.fillMaxWidth())
                }
            },
            right = {
                PanelLabel(stringResource(R.string.setup_requirements))
                CheckItem(level(c.androidVersionOk), stringResource(R.string.setup_req_android), body = stringResource(R.string.setup_req_android_body))
                CheckItem(
                    level(c.nfcPresent && state.nfcOn),
                    stringResource(R.string.setup_req_nfc),
                    body = stringResource(if (c.nfcPresent) R.string.setup_req_nfc_off else R.string.setup_req_nfc_none),
                ) {
                    if (c.nfcPresent && !state.nfcOn) {
                        KioskButton(stringResource(R.string.setup_open_nfc), { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) })
                    }
                }
                CheckItem(level(c.gnssPresent), stringResource(R.string.setup_req_gps))
                CheckItem(
                    level(c.locationOn && state.locationPermission),
                    stringResource(R.string.setup_req_location),
                    body = stringResource(R.string.setup_req_location_body),
                ) {
                    if (!state.locationPermission) {
                        KioskButton(stringResource(R.string.setup_allow_location), {
                            permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        })
                    } else if (!c.locationOn) {
                        KioskButton(stringResource(R.string.setup_open_location), { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) })
                    }
                }
                CheckItem(level(c.playServices), stringResource(R.string.setup_req_play))
            },
        )
    }
}

private fun level(ok: Boolean) = if (ok) StatusLevel.OK else StatusLevel.BAD

@Composable
private fun EnrolStep(state: BusSetupUiState, viewModel: BusSetupViewModel) {
    KioskScaffold(
        topBar = {
            BusTopBar(stringResource(R.string.setup_title), onBack = viewModel::backToCheck) {
                StatPill(stringResource(R.string.setup_step_enrol), DsR.drawable.ms_key)
            }
        },
    ) {
        TwoPanes(
            modifier = Modifier.weight(1f),
            left = {
                Text(stringResource(R.string.setup_enrol_title), fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 28.sp)
                Text(stringResource(R.string.setup_enrol_body), fontSize = 17.sp, color = KioskTokens.Muted)
                OutlinedTextField(
                    value = state.code,
                    onValueChange = viewModel::onCodeChange,
                    label = { Text(stringResource(R.string.setup_code_label)) },
                    isError = state.codeError,
                    supportingText = if (state.codeError) ({ Text(stringResource(R.string.setup_code_error)) }) else null,
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 28.sp, fontFamily = Poppins, letterSpacing = 4.sp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.label,
                    onValueChange = viewModel::onLabelChange,
                    label = { Text(stringResource(R.string.setup_label_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.demo) {
                    InlineNote(stringResource(R.string.setup_demo_note), StatusLevel.WARN)
                } else {
                    OutlinedTextField(
                        value = state.serverUrl,
                        onValueChange = viewModel::onUrlChange,
                        label = { Text(stringResource(R.string.label_server_url)) },
                        isError = state.urlError,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            right = {
                PanelLabel(stringResource(R.string.setup_pin_title))
                Text(stringResource(R.string.setup_pin_body), fontSize = 15.sp, color = KioskTokens.Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PinField(state.pin, viewModel::onPinChange, stringResource(R.string.setup_pin_label), state.pinError, Modifier.weight(1f))
                    PinField(state.pinConfirm, viewModel::onPinConfirmChange, stringResource(R.string.setup_pin_confirm), state.pinError, Modifier.weight(1f))
                }
                if (state.pinError) InlineNote(stringResource(R.string.setup_pin_error), StatusLevel.BAD)
                when (val m = state.message) {
                    is EnrolMessage.InvalidCode -> InlineNote(invalidCodeText(m), StatusLevel.BAD)
                    EnrolMessage.TooManyTries -> InlineNote(stringResource(R.string.enrol_too_many), StatusLevel.WARN)
                    EnrolMessage.UpdateRequired -> InlineNote(stringResource(R.string.problem_update), StatusLevel.BAD)
                    is EnrolMessage.Failed -> InlineNote(stringResource(R.string.enrol_failed, m.reason), StatusLevel.BAD)
                    else -> Unit
                }
                Grow()
                KioskButton(
                    stringResource(if (state.enrolling) R.string.enrol_running else R.string.setup_enrol_button),
                    viewModel::enrol,
                    Modifier.fillMaxWidth(),
                    icon = DsR.drawable.ms_verified,
                    style = KioskButtonStyle.GO,
                    enabled = !state.enrolling,
                    big = true,
                )
            },
        )
    }
}

@Composable
private fun PinField(value: String, onChange: (String) -> Unit, label: String, error: Boolean, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        isError = error,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = modifier,
    )
}
