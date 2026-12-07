package com.eelam.tototwende.feature.onboarding

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.KioskButton
import com.eelam.tototwende.core.designsystem.KioskButtonStyle
import com.eelam.tototwende.core.designsystem.KioskIcon
import com.eelam.tototwende.core.designsystem.KioskScaffold
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.KioskTopBar
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.designsystem.TotoTwendeKioskTheme
import com.eelam.tototwende.core.designsystem.R as DsR

const val CHOOSER_ROUTE = "chooser"

internal fun NavGraphBuilder.chooserScreen(
    onParent: () -> Unit,
    onBusTablet: () -> Unit,
    onHowItWorks: () -> Unit,
    onFieldTests: (() -> Unit)?,
    onDemo: ((DemoKind) -> Unit)?,
    notice: @Composable () -> Unit,
) {
    composable(CHOOSER_ROUTE) {
        ChooserScreen(onParent = onParent, onBusTablet = onBusTablet, onHowItWorks = onHowItWorks, onFieldTests = onFieldTests, onDemo = onDemo)
        notice()
    }
}

private enum class DeviceUse { PARENT, BUS }

/**
 * "How will this device be used?" (notes §07.1.2, mockup T0). Pick a card, then
 * Continue. Nothing is stored here: the mode is written only after the parent's code is
 * verified or the tablet's enrolment is accepted, so an abandoned setup lands back here.
 */
@Composable
fun ChooserScreen(
    onParent: () -> Unit,
    onBusTablet: () -> Unit,
    onHowItWorks: () -> Unit,
    onFieldTests: (() -> Unit)? = null,
    onDemo: ((DemoKind) -> Unit)? = null,
) {
    var selected by rememberSaveable { mutableStateOf<DeviceUse?>(null) }

    KioskScaffold(
        topBar = {
            KioskTopBar(
                title = stringResource(R.string.chooser_welcome),
                pills = { HowItWorksPill(onHowItWorks, compact = windowWidth() < 600.dp) },
            )
        },
    ) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth >= 600.dp
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (wide) Modifier.fillMaxHeight() else Modifier.verticalScroll(rememberScrollState())),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Column {
                    Text(
                        stringResource(R.string.chooser_title),
                        fontFamily = Poppins,
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp,
                        lineHeight = 38.sp,
                    )
                    // The question in the other language too: whoever sets up the
                    // tablet may read only one of them (mockup T0).
                    Text(
                        stringResource(R.string.chooser_title_other_language),
                        fontSize = 18.sp,
                        color = KioskTokens.Muted,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                val parent: @Composable (Modifier) -> Unit = { m ->
                    ModeCard(
                        title = stringResource(R.string.chooser_parent),
                        detail = stringResource(R.string.chooser_parent_detail),
                        icon = DsR.drawable.ms_family_restroom,
                        selected = selected == DeviceUse.PARENT,
                        onClick = { selected = DeviceUse.PARENT },
                        modifier = m,
                    )
                }
                val bus: @Composable (Modifier) -> Unit = { m ->
                    ModeCard(
                        title = stringResource(R.string.chooser_bus),
                        detail = stringResource(R.string.chooser_bus_detail),
                        icon = DsR.drawable.ms_directions_bus,
                        selected = selected == DeviceUse.BUS,
                        onClick = { selected = DeviceUse.BUS },
                        modifier = m,
                    )
                }
                if (wide) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        parent(Modifier.weight(1f).fillMaxHeight())
                        bus(Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    parent(Modifier.fillMaxWidth().heightIn(min = 200.dp))
                    bus(Modifier.fillMaxWidth().heightIn(min = 200.dp))
                }
                Footer(
                    wide = wide,
                    note = stringResource(
                        when (selected) {
                            DeviceUse.PARENT -> R.string.chooser_parent_next
                            DeviceUse.BUS -> R.string.chooser_bus_next
                            null -> R.string.chooser_pick
                        },
                    ),
                    enabled = selected != null,
                    onContinue = {
                        when (selected) {
                            DeviceUse.BUS -> onBusTablet()
                            DeviceUse.PARENT -> onParent()
                            null -> Unit
                        }
                    },
                )
                if (onFieldTests != null || onDemo != null) {
                    Column {
                        onDemo?.let { DemoLink(it) }
                        onFieldTests?.let { FieldTestsLink(it) }
                    }
                }
            }
        }
    }
}

/**
 * Field-test build: the GPS, NFC and route tests open straight from here, with no
 * enrolment and no mode stored, as they did before bus mode needed a server. Remove
 * this link before the pilot.
 */
@Composable
private fun FieldTestsLink(onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KioskIcon(DsR.drawable.ms_satellite_alt, tint = KioskTokens.Muted)
        Text(stringResource(R.string.chooser_field_tests), fontSize = 15.sp, color = KioskTokens.Muted, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Footer(wide: Boolean, note: String, enabled: Boolean, onContinue: () -> Unit) {
    val button: @Composable (Modifier) -> Unit = { m ->
        KioskButton(
            text = stringResource(R.string.chooser_continue),
            onClick = onContinue,
            trailingIcon = DsR.drawable.ms_arrow_forward,
            style = KioskButtonStyle.GO,
            big = true,
            enabled = enabled,
            modifier = m,
        )
    }
    val noteText: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(note, fontSize = 15.sp, color = KioskTokens.Muted)
            Text(stringResource(R.string.chooser_field_test_note), fontSize = 13.sp, color = KioskTokens.Faint)
        }
    }
    if (wide) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            noteText(Modifier.weight(1f))
            button(Modifier.width(300.dp))
        }
    } else {
        noteText(Modifier.fillMaxWidth())
        button(Modifier.fillMaxWidth())
    }
}

@Composable
private fun windowWidth(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }

/** Opens "How TotoTwende works" again. Icon only on phones, so the title keeps its room. */
@Composable
private fun HowItWorksPill(onClick: () -> Unit, compact: Boolean) {
    val label = stringResource(R.string.how_title)
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(KioskTokens.Pill)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .then(if (compact) Modifier.semantics { contentDescription = label } else Modifier)
            .padding(horizontal = if (compact) 13.dp else 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KioskIcon(DsR.drawable.ms_touch_app, size = 22.dp)
        if (!compact) Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** A device-use card (.mode): big icon, Poppins title, one line; yellow when chosen. */
@Composable
private fun ModeCard(
    title: String,
    detail: String,
    @DrawableRes icon: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(28.dp)
    val content = if (selected) BrandColors.NightNavy else Color.White
    Box(
        modifier
            .background(if (selected) BrandColors.BusYellow else Color(0x14FFFFFF), shape)
            .border(3.dp, if (selected) BrandColors.BusYellow else Color(0x2EFFFFFF), shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 26.dp, vertical = 22.dp),
    ) {
        Column(
            Modifier.align(Alignment.CenterStart),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KioskIcon(icon, size = 96.dp, tint = content)
            Text(title, fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 33.sp, color = content)
            Text(detail, fontSize = 17.sp, color = content.copy(alpha = 0.8f))
        }
        if (selected) {
            KioskIcon(DsR.drawable.ms_check_circle, size = 40.dp, tint = content, modifier = Modifier.align(Alignment.TopEnd))
        }
    }
}

@Preview(widthDp = 1000, heightDp = 640)
@Composable
private fun ChooserTabletPreview() {
    TotoTwendeKioskTheme { ChooserScreen(onParent = {}, onBusTablet = {}, onHowItWorks = {}) }
}

@Preview(widthDp = 400, heightDp = 860)
@Composable
private fun ChooserPhonePreview() {
    TotoTwendeKioskTheme { ChooserScreen(onParent = {}, onBusTablet = {}, onHowItWorks = {}) }
}
