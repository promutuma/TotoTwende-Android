package com.eelam.tototwende.feature.onboarding

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.KioskButton
import com.eelam.tototwende.core.designsystem.KioskButtonStyle
import com.eelam.tototwende.core.designsystem.KioskIcon
import com.eelam.tototwende.core.designsystem.KioskScaffold
import com.eelam.tototwende.core.designsystem.KioskTokens
import com.eelam.tototwende.core.designsystem.KioskTopBar
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.designsystem.TotoTwendeKioskTheme
import kotlinx.coroutines.launch
import com.eelam.tototwende.core.designsystem.R as DsR

private enum class HowPage(@StringRes val title: Int, @StringRes val body: Int) {
    TAP(R.string.how_tap_title, R.string.how_tap_body),
    PARENTS(R.string.how_parents_title, R.string.how_parents_body),
    PRIVATE(R.string.how_private_title, R.string.how_private_body),
}

/**
 * "How TotoTwende works": three short pages before the first-launch chooser, shown once
 * (then from the chooser's "How TotoTwende works" button). What the product does, for
 * whoever sets up the device: the tap, what parents see, the privacy promise.
 * Each page has a small looping illustration that runs only while the page is on screen.
 */
@Composable
fun HowItWorksScreen(onDone: () -> Unit, onBack: (() -> Unit)?) {
    val pages = HowPage.entries
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberReducedMotion()
    val last = pager.currentPage == pages.lastIndex

    KioskScaffold(
        topBar = {
            KioskTopBar(
                title = stringResource(R.string.how_title),
                onBack = onBack,
                backLabel = stringResource(R.string.how_back),
            )
        },
    ) {
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { index ->
            PageContent(pages[index], animate = !reducedMotion && pager.currentPage == index)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 600.dp
            val skip: @Composable (Modifier) -> Unit = { m ->
                KioskButton(
                    stringResource(R.string.how_skip),
                    onDone,
                    m.graphicsLayer { alpha = if (last) 0f else 1f },
                    enabled = !last,
                )
            }
            val next: @Composable (Modifier) -> Unit = { m ->
                KioskButton(
                    stringResource(if (last) R.string.how_start else R.string.how_next),
                    onClick = {
                        if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                    },
                    modifier = m,
                    trailingIcon = DsR.drawable.ms_arrow_forward,
                    style = KioskButtonStyle.GO,
                    big = true,
                )
            }
            val dots: @Composable (Modifier) -> Unit = { m -> PageDots(count = pages.size, current = pager.currentPage, modifier = m) }
            if (wide) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    skip(Modifier.width(180.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { dots(Modifier) }
                    next(Modifier.width(260.dp))
                }
            } else {
                // Phones: dots on their own line so "Get started" fits on one line.
                Column(verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    dots(Modifier)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        skip(Modifier.weight(1f))
                        next(Modifier.weight(1.6f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PageContent(page: HowPage, animate: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val illustration: @Composable (Modifier) -> Unit = { m ->
            Box(m, contentAlignment = Alignment.Center) {
                when (page) {
                    HowPage.TAP -> TapIllustration(animate)
                    HowPage.PARENTS -> TripIllustration(animate)
                    HowPage.PRIVATE -> PrivacyIllustration(animate)
                }
            }
        }
        val text: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(page.title), fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp)
                Text(stringResource(page.body), fontSize = 19.sp, lineHeight = 27.sp, color = KioskTokens.Muted)
                if (page == HowPage.PRIVATE) {
                    Text(stringResource(R.string.how_field_test_note), fontSize = 15.sp, color = BrandColors.BusYellow)
                }
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                illustration(Modifier.weight(1f))
                text(Modifier.weight(1f))
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            ) {
                illustration(Modifier.fillMaxWidth())
                text(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.how_page_of, current + 1, count)
    Row(modifier.semantics { contentDescription = description }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(count) { i ->
            val width by animateDpAsState(if (i == current) 30.dp else 10.dp, tween(250), label = "dot")
            val color by animateColorAsState(if (i == current) BrandColors.BusYellow else KioskTokens.Faint, tween(250), label = "dotColor")
            Box(Modifier.size(width, 10.dp).clip(RoundedCornerShape(5.dp)).background(color))
        }
    }
}

/** A card tap: the card in a yellow disc, mint rings rippling out like the logo's tap waves. */
@Composable
private fun TapIllustration(animate: Boolean) {
    val progress = if (animate) {
        val t = rememberInfiniteTransition(label = "tap")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "ripple").value
    } else {
        0.35f
    }
    Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val inner = 64.dp.toPx()
            val outer = size.minDimension / 2 - 4.dp.toPx()
            repeat(2) { k ->
                val f = (progress + k * 0.5f) % 1f
                drawCircle(
                    color = BrandColors.Mint.copy(alpha = (1f - f) * 0.7f),
                    radius = lerp(inner, outer, f),
                    style = Stroke(width = 6.dp.toPx()),
                )
            }
        }
        Box(Modifier.size(128.dp).clip(CircleShape).background(BrandColors.BusYellow), contentAlignment = Alignment.Center) {
            KioskIcon(DsR.drawable.ms_contactless, size = 72.dp, tint = BrandColors.NightNavy)
        }
    }
}

/** The bus drives from school to home; a tick pops up at home when it arrives. */
@Composable
private fun TripIllustration(animate: Boolean) {
    val position = if (animate) {
        val t = rememberInfiniteTransition(label = "trip")
        t.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                keyframes {
                    durationMillis = 3600
                    0f at 0
                    0f at 400
                    1f at 2400 using FastOutSlowInEasing
                    1f at 3600
                },
            ),
            label = "bus",
        ).value
    } else {
        1f
    }
    val arrived by animateFloatAsState(if (position >= 0.98f) 1f else 0f, tween(220), label = "arrived")

    BoxWithConstraints(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
        val stop = 76.dp
        val bus = 64.dp
        val track = maxWidth.coerceAtMost(420.dp)
        Box(Modifier.width(track).height(220.dp)) {
            Canvas(Modifier.fillMaxWidth().height(4.dp).align(Alignment.Center)) {
                drawLine(
                    color = KioskTokens.Faint,
                    start = Offset(stop.toPx() / 2, size.height / 2),
                    end = Offset(size.width - stop.toPx() / 2, size.height / 2),
                    strokeWidth = 4.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f)),
                )
            }
            Place(DsR.drawable.ms_school, KioskTokens.Button, Modifier.size(stop).align(Alignment.CenterStart))
            Place(DsR.drawable.ms_home, BrandColors.TwendeGreen, Modifier.size(stop).align(Alignment.CenterEnd))
            KioskIcon(
                DsR.drawable.ms_directions_bus,
                size = bus,
                tint = BrandColors.BusYellow,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = lerpDp(stop - 8.dp, track - stop - bus + 8.dp, position), y = (-48).dp),
            )
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 16.dp)
                    .graphicsLayer {
                        alpha = arrived
                        scaleX = 0.6f + 0.4f * arrived
                        scaleY = 0.6f + 0.4f * arrived
                    }
                    .clip(RoundedCornerShape(18.dp))
                    .background(BrandColors.Mint)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                KioskIcon(DsR.drawable.ms_check_circle, size = 28.dp, tint = BrandColors.NightNavy)
            }
        }
    }
}

@Composable
private fun Place(@DrawableRes icon: Int, background: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Box(modifier.clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
        KioskIcon(icon, size = 40.dp)
    }
}

/** A lock in a green disc, breathing slowly, with a soft mint ring. */
@Composable
private fun PrivacyIllustration(animate: Boolean) {
    val breath = if (animate) {
        val t = rememberInfiniteTransition(label = "privacy")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath").value
    } else {
        0.5f
    }
    Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                color = BrandColors.Mint.copy(alpha = 0.25f + 0.35f * breath),
                radius = size.minDimension / 2 - lerp(26.dp.toPx(), 10.dp.toPx(), breath),
                style = Stroke(width = 6.dp.toPx()),
            )
        }
        Box(
            Modifier
                .size(140.dp)
                .graphicsLayer {
                    scaleX = 1f + 0.05f * breath
                    scaleY = 1f + 0.05f * breath
                }
                .clip(CircleShape)
                .background(BrandColors.TwendeGreen),
            contentAlignment = Alignment.Center,
        ) {
            KioskIcon(DsR.drawable.ms_lock, size = 72.dp)
        }
    }
}

@Preview(widthDp = 1000, heightDp = 640)
@Composable
private fun HowItWorksTabletPreview() {
    TotoTwendeKioskTheme { HowItWorksScreen(onDone = {}, onBack = null) }
}

@Preview(widthDp = 400, heightDp = 860)
@Composable
private fun HowItWorksPhonePreview() {
    TotoTwendeKioskTheme { HowItWorksScreen(onDone = {}, onBack = {}) }
}
