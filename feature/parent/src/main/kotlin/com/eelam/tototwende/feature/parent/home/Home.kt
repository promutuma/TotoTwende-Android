package com.eelam.tototwende.feature.parent.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.Child
import com.eelam.tototwende.feature.parent.R
import com.eelam.tototwende.feature.parent.data.ChildrenRepository
import com.eelam.tototwende.feature.parent.data.ChildrenSnapshot
import com.eelam.tototwende.feature.parent.data.PhoneNumbers
import com.eelam.tototwende.feature.parent.session.ParentSession
import com.eelam.tototwende.feature.parent.ui.ErrorNote
import com.eelam.tototwende.feature.parent.ui.ParentScaffold
import com.eelam.tototwende.feature.parent.ui.StateChip
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.time.LocalTime
import java.util.Date
import javax.inject.Inject
import com.eelam.tototwende.core.designsystem.R as DsR

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val children: ChildrenRepository,
    session: ParentSession,
) : ViewModel() {
    val snapshot: StateFlow<ChildrenSnapshot?> = children.snapshot
    val guardian = session.guardian
    val phone: String? = session.phone

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** Null, or why the last refresh failed (the cached list stays on screen). */
    private val _offline = MutableStateFlow(false)
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            val result = children.refresh()
            _offline.value = result !is ApiResult.Ok
            _refreshing.value = false
        }
    }
}

/**
 * Home (mockups P6 to P10): one card per child with today's status in plain facts.
 * "No tap recorded", never "absent" (N9). Last known list shown at once, offline too.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParentHomeScreen(
    onChild: (String) -> Unit,
    onConsent: (String) -> Unit,
    onAccount: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val guardian by viewModel.guardian.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    ParentScaffold(
        title = guardian?.displayName?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.home_greeting, it.substringBefore(' ')) }
            ?: stringResource(R.string.home_title),
        actions = {
            IconButton(onClick = onAccount) {
                Icon(painterResource(DsR.drawable.ms_settings), contentDescription = stringResource(R.string.account_title))
            }
        },
    ) { padding ->
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = viewModel::refresh, modifier = Modifier.fillMaxSize().padding(padding)) {
            val list = snapshot?.children.orEmpty()
            LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (offline && snapshot != null) {
                    item {
                        ErrorNote(stringResource(R.string.home_offline, timeText(snapshot!!.fetchedAt)), warning = true)
                    }
                }
                if (snapshot == null && !refreshing) {
                    item { ErrorNote(stringResource(R.string.error_offline)) }
                }
                if (snapshot != null && list.isEmpty()) {
                    item { NoChildren(viewModel.phone, viewModel::refresh) }
                }
                items(list, key = { it.studentId }) { child ->
                    ChildCard(child, offline, onClick = { onChild(child.studentId) }, onConsent = { onConsent(child.studentId) })
                }
            }
        }
    }
}

@Composable
private fun NoChildren(phone: String?, onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.home_no_children_title), style = MaterialTheme.typography.titleLarge, fontFamily = Poppins)
        Text(stringResource(R.string.home_no_children_body), style = MaterialTheme.typography.bodyLarge)
        phone?.let { Text(PhoneNumbers.mask(it), style = MaterialTheme.typography.titleMedium) }
        Text(stringResource(R.string.home_no_children_safety), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.home_check_again)) }
    }
}

@Composable
private fun ChildCard(child: Child, offline: Boolean, onClick: () -> Unit, onConsent: () -> Unit) {
    val live = child.tripActive && child.consentStatus == Child.CONSENT_ACTIVE
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        border = if (live) BorderStroke(2.dp, BrandColors.TwendeGreen) else null,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(BrandColors.NightNavy),
                    contentAlignment = Alignment.Center,
                ) {
                    // Initial only: no photos of children (N1).
                    Text(child.firstName.take(1), color = BrandColors.BusYellow, fontFamily = Poppins, fontWeight = FontWeight.Bold)
                }
                Column {
                    Text(child.firstName, style = MaterialTheme.typography.titleLarge, fontFamily = Poppins, fontWeight = FontWeight.SemiBold)
                    Text(child.school.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (child.consentStatus != Child.CONSENT_ACTIVE) {
                Text(stringResource(R.string.home_alerts_off, child.firstName), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onConsent) { Text(stringResource(R.string.home_allow_alerts)) }
                return@Column
            }
            val pmNow = LocalTime.now().hour >= 12 && child.today.pm != Child.NO_TRIP
            val main = if (pmNow) child.today.pm else child.today.am
            val (icon, tint) = stateLook(main)
            StateChip(stateText(main), icon, tint)
            // The chip shows the trip that matters now; this line the other one of the day.
            Text(
                if (pmNow) stringResource(R.string.home_other_morning, stateText(child.today.am))
                else stringResource(R.string.home_other_afternoon, stateText(child.today.pm)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (live) {
                Text(
                    stringResource(if (offline) R.string.home_live_needs_internet else R.string.home_trip_running),
                    style = MaterialTheme.typography.bodyMedium,
                    color = BrandColors.TwendeGreen,
                )
            }
            if (child.cardStatus == "lost") {
                StateChip(stringResource(R.string.home_card_lost), DsR.drawable.ms_warning, BrandColors.Amber)
                Text(stringResource(R.string.home_card_lost_body, child.firstName), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun stateText(state: String) = stringResource(
    when (state) {
        Child.BOARDED -> R.string.state_boarded
        Child.ALIGHTED -> R.string.state_alighted
        Child.NO_TAP_RECORDED -> R.string.state_no_tap
        Child.SCHEDULED -> R.string.state_scheduled
        else -> R.string.state_no_trip
    },
)

private fun stateLook(state: String) = when (state) {
    Child.BOARDED -> DsR.drawable.ms_directions_bus to BrandColors.TwendeGreen
    Child.ALIGHTED -> DsR.drawable.ms_check_circle to BrandColors.TwendeGreen
    Child.NO_TAP_RECORDED -> DsR.drawable.ms_schedule to BrandColors.Amber
    Child.SCHEDULED -> DsR.drawable.ms_schedule to BrandColors.Blue
    else -> DsR.drawable.ms_home to BrandColors.NightNavy
}

internal fun timeText(millis: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(millis))
