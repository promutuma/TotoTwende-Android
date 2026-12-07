package com.eelam.tototwende.feature.parent.account

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.NotificationPrefs
import com.eelam.tototwende.core.network.School
import com.eelam.tototwende.feature.parent.R
import com.eelam.tototwende.feature.parent.data.ChildrenRepository
import com.eelam.tototwende.feature.parent.data.PhoneNumbers
import com.eelam.tototwende.feature.parent.session.ParentSession
import com.eelam.tototwende.feature.parent.ui.ErrorNote
import com.eelam.tototwende.feature.parent.ui.ParentScaffold
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.eelam.tototwende.core.designsystem.R as DsR

data class AccountUiState(
    val prefs: NotificationPrefs = NotificationPrefs(delay = true, tripStatus = true),
    val saving: Boolean = false,
    val error: Boolean = false,
    val signedOut: Boolean = false,
    val busy: Boolean = false,
)

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val session: ParentSession,
    private val children: ChildrenRepository,
    val appInfo: AppInfo,
) : ViewModel() {
    val guardian = session.guardian
    val phone: String? = session.phone

    /** Each school once, for the "contact the school" rows (office line only, N10). */
    val schools: List<School> = children.snapshot.value?.children.orEmpty().map { it.school }.distinctBy { it.id }

    private val _state = MutableStateFlow(AccountUiState(prefs = session.guardian.value?.notificationPrefs ?: NotificationPrefs(true, true)))
    val state: StateFlow<AccountUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            (session.call { me() } as? ApiResult.Ok)?.body?.let { me ->
                session.updateGuardian(me)
                _state.update { it.copy(prefs = me.notificationPrefs) }
            }
        }
    }

    fun setDelay(on: Boolean) = save(_state.value.prefs.copy(delay = on))

    fun setTripStatus(on: Boolean) = save(_state.value.prefs.copy(tripStatus = on))

    private fun save(prefs: NotificationPrefs) {
        val before = _state.value.prefs
        _state.update { it.copy(prefs = prefs, saving = true, error = false) }
        viewModelScope.launch {
            when (val result = session.call { updateNotificationPrefs(prefs) }) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(prefs = result.body, saving = false) }
                    session.guardian.value?.let { session.updateGuardian(it.copy(notificationPrefs = result.body)) }
                }
                else -> _state.update { it.copy(prefs = before, saving = false, error = true) }
            }
        }
    }

    fun signOut(everywhere: Boolean) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            session.signOut(everywhere)
            children.clear()
            _state.update { it.copy(busy = false, signedOut = true) }
        }
    }

    /** Leaves parent mode completely so the phone can be set up as a bus tablet (notes 07 §1.3). */
    fun becomeBusTablet() {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            session.signOut(everywhere = false)
            children.clear()
            _state.update { it.copy(busy = false, signedOut = true) }
        }
    }
}

private enum class Confirm { SIGN_OUT, SIGN_OUT_ALL, BUS_TABLET }

@Composable
fun AccountScreen(
    onBack: () -> Unit,
    onPrivacy: () -> Unit,
    onSignedOut: () -> Unit,
    onBusTablet: () -> Unit,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val guardian by viewModel.guardian.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirm by rememberSaveable { mutableStateOf<Confirm?>(null) }
    var toBus by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.signedOut) {
        if (state.signedOut) if (toBus) onBusTablet() else onSignedOut()
    }
    ParentScaffold(title = stringResource(R.string.account_title), onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            guardian?.displayName?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            }
            Text(guardian?.phoneMasked ?: viewModel.phone?.let(PhoneNumbers::mask).orEmpty(), style = MaterialTheme.typography.bodyLarge)

            Section(R.string.account_alerts)
            Text(
                stringResource(R.string.account_alerts_always),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Toggle(R.string.account_alert_delay, R.string.account_alert_delay_body, state.prefs.delay != false, !state.saving, viewModel::setDelay)
            Toggle(R.string.account_alert_trip, R.string.account_alert_trip_body, state.prefs.tripStatus != false, !state.saving, viewModel::setTripStatus)
            if (state.error) ErrorNote(stringResource(R.string.account_save_failed))

            Section(R.string.account_language)
            LinkRow(DsR.drawable.ms_translate, stringResource(R.string.account_language_body)) {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))
                } else {
                    Intent(Settings.ACTION_LOCALE_SETTINGS)
                }
                runCatching { context.startActivity(intent) }
            }

            if (viewModel.schools.isNotEmpty()) {
                Section(R.string.account_contact_school)
                viewModel.schools.forEach { school ->
                    val phone = school.officePhone
                    LinkRow(DsR.drawable.ms_school, if (phone != null) "${school.name} · $phone" else school.name) {
                        if (phone != null) runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))) }
                    }
                }
            }

            Section(R.string.account_privacy)
            LinkRow(DsR.drawable.ms_verified, stringResource(R.string.account_privacy_body), onClick = onPrivacy)

            Section(R.string.account_device)
            LinkRow(DsR.drawable.ms_logout, stringResource(R.string.account_sign_out)) { confirm = Confirm.SIGN_OUT }
            LinkRow(DsR.drawable.ms_lock, stringResource(R.string.account_sign_out_all)) { confirm = Confirm.SIGN_OUT_ALL }
            LinkRow(DsR.drawable.ms_directions_bus, stringResource(R.string.account_bus_tablet)) { confirm = Confirm.BUS_TABLET }

            Text(
                stringResource(R.string.account_version, viewModel.appInfo.versionName),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
    confirm?.let { which ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = {
                Text(
                    stringResource(
                        when (which) {
                            Confirm.SIGN_OUT -> R.string.account_sign_out
                            Confirm.SIGN_OUT_ALL -> R.string.account_sign_out_all
                            Confirm.BUS_TABLET -> R.string.account_bus_tablet
                        },
                    ),
                )
            },
            text = {
                Text(
                    stringResource(
                        when (which) {
                            Confirm.SIGN_OUT -> R.string.account_sign_out_body
                            Confirm.SIGN_OUT_ALL -> R.string.account_sign_out_all_body
                            Confirm.BUS_TABLET -> R.string.account_bus_tablet_body
                        },
                    ),
                )
            },
            confirmButton = {
                TextButton(enabled = !state.busy, onClick = {
                    confirm = null
                    when (which) {
                        Confirm.SIGN_OUT -> viewModel.signOut(false)
                        Confirm.SIGN_OUT_ALL -> viewModel.signOut(true)
                        Confirm.BUS_TABLET -> {
                            toBus = true
                            viewModel.becomeBusTablet()
                        }
                    }
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Section(title: Int) {
    HorizontalDivider(Modifier.padding(top = 18.dp, bottom = 8.dp))
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = BrandColors.NightNavy)
}

@Composable
private fun Toggle(title: Int, body: Int, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun LinkRow(icon: Int, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = BrandColors.NightNavy)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}
