package com.eelam.tototwende.feature.bus.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.eelam.tototwende.core.designsystem.Panel
import com.eelam.tototwende.core.designsystem.ScrollPanel

/** Width from which bus screens use the side-by-side tablet layout of the mockups. */
val TwoPaneMinWidth = 760.dp

/**
 * The two-panel body of most bus mockups (T1, T21, T22, T27): a growing left panel and a
 * fixed-width right panel on a tablet; stacked and scrolling on a narrow screen. Pass
 * null for [right] to show only the left panel. [rightPanel] false lays the right side
 * out without a panel background (T23, T24). [rightFooter] stays pinned under the right
 * side on a tablet while the rest of that side scrolls (only used without a right panel).
 */
@Composable
fun TwoPanes(
    modifier: Modifier = Modifier,
    rightWidth: Dp = 470.dp,
    leftAlignment: Alignment.Horizontal = Alignment.Start,
    leftPanel: Boolean = true,
    rightPanel: Boolean = true,
    left: @Composable ColumnScope.() -> Unit,
    right: (@Composable ColumnScope.() -> Unit)? = null,
    rightFooter: (@Composable ColumnScope.() -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (maxWidth >= TwoPaneMinWidth) {
            Row(Modifier.fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Side(leftPanel, Modifier.weight(1f).fillMaxHeight(), leftAlignment, Arrangement.spacedBy(12.dp), scroll = false, content = left)
                if (right != null && rightFooter != null) {
                    Column(Modifier.width(rightWidth).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Side(rightPanel, Modifier.fillMaxWidth().weight(1f), Alignment.Start, Arrangement.spacedBy(10.dp), scroll = true, content = right)
                        rightFooter()
                    }
                } else if (right != null) {
                    Side(rightPanel, Modifier.width(rightWidth).fillMaxHeight(), Alignment.Start, Arrangement.spacedBy(10.dp), scroll = true, content = right)
                }
            }
        } else {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (leftPanel) {
                    Panel(Modifier.fillMaxWidth(), horizontalAlignment = leftAlignment, content = left)
                } else {
                    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), leftAlignment, left)
                }
                if (right != null) {
                    if (rightPanel) {
                        Panel(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), content = right)
                    } else {
                        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), content = right)
                    }
                }
                if (rightFooter != null) {
                    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), content = rightFooter)
                }
            }
        }
    }
}

@Composable
private fun Side(
    panel: Boolean,
    modifier: Modifier,
    alignment: Alignment.Horizontal,
    arrangement: Arrangement.Vertical,
    scroll: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (panel) {
        ScrollPanel(modifier, verticalArrangement = arrangement, horizontalAlignment = alignment, content = content)
    } else {
        if (scroll) {
            // Scrolls like ScrollPanel, so a short tablet never cuts off the bottom buttons.
            FillScrollColumn(modifier, arrangement, alignment, content)
        } else {
            // Plain column: a child with fillMaxSize (the T24 result card) fills the pane.
            Column(modifier, arrangement, alignment, content)
        }
    }
}

/**
 * A column that fills the height it is given and scrolls when its content is taller, so
 * [com.eelam.tototwende.core.designsystem.Grow] still pushes the last buttons to the bottom.
 * Needs a bounded height.
 */
@Composable
fun FillScrollColumn(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(10.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier) {
        val minHeight = maxHeight
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .then(if (minHeight != Dp.Infinity) Modifier.heightIn(min = minHeight) else Modifier),
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            content = content,
        )
    }
}
