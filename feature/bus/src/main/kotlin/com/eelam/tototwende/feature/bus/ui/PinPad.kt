package com.eelam.tototwende.feature.bus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.KioskIcon
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.feature.bus.R
import com.eelam.tototwende.core.designsystem.R as DsR

/** Six dots for the digits typed so far; never shows the digits. */
@Composable
fun PinDots(length: Int, filled: Int, modifier: Modifier = Modifier, error: Boolean = false) {
    val label = stringResource(R.string.pin_dots_description, filled, length)
    Row(modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(length) { i ->
            Box(
                Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (i < filled) (if (error) BrandColors.Error else BrandColors.Mint) else Color.Transparent)
                    .border(2.dp, if (error) BrandColors.Error else KioskTokens.Muted, CircleShape),
            )
        }
    }
}

/** Large-key number pad (≥ 64 dp keys, handbook §9: gloves, moving bus, low literacy). */
@Composable
fun PinPad(onDigit: (Char) -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val rows = listOf("123", "456", "789")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { d -> Key(Modifier.weight(1f), enabled, onClick = { onDigit(d) }) { KeyText(d.toString()) } }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f))
            Key(Modifier.weight(1f), enabled, onClick = { onDigit('0') }) { KeyText("0") }
            val deleteLabel = stringResource(R.string.pin_delete)
            Key(Modifier.weight(1f).semantics { contentDescription = deleteLabel }, enabled, onClick = onDelete) {
                KioskIcon(DsR.drawable.ms_undo, size = 28.dp)
            }
        }
    }
}

@Composable
private fun Key(modifier: Modifier, enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier
            .height(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(KioskTokens.Button)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun KeyText(text: String) {
    Text(text, fontFamily = Poppins, fontWeight = FontWeight.SemiBold, fontSize = 28.sp)
}
