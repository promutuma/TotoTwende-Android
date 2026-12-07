package com.eelam.tototwende.feature.onboarding

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eelam.tototwende.core.designsystem.KioskIcon
import com.eelam.tototwende.core.designsystem.R as DsR

/** Which side of TotoTwende the demo shows. */
enum class DemoKind { PARENT, BUS }

private val DemoAmber = Color(0xFFFFC94D)
private val DemoInk = Color(0xFF3A2A00)

/** The chooser's "Try a demo" link (only in builds that allow demos). */
@Composable
internal fun DemoLink(onStart: (DemoKind) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button) { picking = true }
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KioskIcon(DsR.drawable.ms_play_arrow, tint = DemoAmber)
        Text(stringResource(R.string.chooser_demo), fontSize = 15.sp, color = DemoAmber, fontWeight = FontWeight.SemiBold)
    }
    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(stringResource(R.string.demo_pick_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.demo_pick_body))
                    DemoChoice(DsR.drawable.ms_family_restroom, R.string.demo_parent, R.string.demo_parent_body) {
                        picking = false
                        onStart(DemoKind.PARENT)
                    }
                    DemoChoice(DsR.drawable.ms_directions_bus, R.string.demo_bus, R.string.demo_bus_body) {
                        picking = false
                        onStart(DemoKind.BUS)
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.demo_cancel)) } },
        )
    }
}

@Composable
private fun DemoChoice(@DrawableRes icon: Int, title: Int, body: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x14000000))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        KioskIcon(icon, size = 32.dp)
        Column {
            Text(stringResource(title), fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(stringResource(body), fontSize = 14.sp)
        }
    }
}

/**
 * Amber strip at the top of every screen while a demo runs, so nobody takes sample data for
 * a real child. It takes the status bar area itself; the screens below get the insets
 * already consumed. "Leave demo" asks first, then erases what the demo created.
 */
@Composable
fun DemoBar(onLeave: () -> Unit, modifier: Modifier = Modifier) {
    var asking by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .background(DemoAmber)
            .windowInsetsPadding(
                WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            )
            .heightIn(min = 40.dp)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KioskIcon(DsR.drawable.ms_play_arrow, size = 20.dp, tint = DemoInk)
        Text(
            stringResource(R.string.demo_bar),
            color = DemoInk,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { asking = true }) {
            Text(stringResource(R.string.demo_leave), color = DemoInk, fontWeight = FontWeight.Bold)
        }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.demo_leave_title)) },
            text = { Text(stringResource(R.string.demo_leave_body)) },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    onLeave()
                }) { Text(stringResource(R.string.demo_leave_confirm)) }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.demo_stay)) } },
        )
    }
}
