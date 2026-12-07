package com.eelam.tototwende.core.designsystem

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

// Kiosk components for bus mode, after mockups/tablet.html (.tbar, .stat, .panel, .tbtn,
// .tool, .crow, .kv, .gtab, .ring). The mockups are not pixel specs (handbook §9); these
// components are the real design system.

/** Fills and outlines on the navy background, from the mockup CSS. */
object KioskTokens {
    val TopBar = Color(0x33000000)
    val Panel = Color(0x12FFFFFF)
    val PanelStrong = Color(0x17FFFFFF)
    val Button = Color(0x1FFFFFFF)
    val Pill = Color(0x1AFFFFFF)
    val Divider = Color(0x1FFFFFFF)
    val Muted = Color(0xBFFFFFFF)
    val Faint = Color(0x99FFFFFF)
    val MinTouch = 64.dp
}

enum class StatusLevel(@param:DrawableRes val icon: Int) {
    OK(R.drawable.ms_check),
    WARN(R.drawable.ms_warning),
    BAD(R.drawable.ms_close),
    UNKNOWN(R.drawable.ms_hourglass_top),
}

/** Fill colour for circles and badges. */
@Composable
fun StatusLevel.color(): Color {
    val colors = LocalStatusColors.current
    return when (this) {
        StatusLevel.OK -> colors.ok
        StatusLevel.WARN -> colors.warn
        StatusLevel.BAD -> colors.bad
        StatusLevel.UNKNOWN -> colors.unknown
    }
}

/** Colour for words in this status on the screen background. */
@Composable
fun StatusLevel.textColor(): Color {
    val colors = LocalStatusColors.current
    return when (this) {
        StatusLevel.OK -> colors.okText
        StatusLevel.WARN -> colors.warnText
        StatusLevel.BAD -> colors.badText
        StatusLevel.UNKNOWN -> KioskTokens.Muted
    }
}

@Composable
fun StatusLevel.onColor(): Color =
    if (this == StatusLevel.WARN) LocalStatusColors.current.onWarn else LocalStatusColors.current.onStatus

@Composable
fun KioskIcon(@DrawableRes icon: Int, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = LocalContentColor.current) {
    Icon(painterResource(icon), contentDescription = null, modifier = modifier.size(size), tint = tint)
}

/**
 * Full-screen kiosk page: navy background, top bar, then the body with the mockups'
 * 18 x 22 dp padding. The body is a [Column]; screens lay out panels inside it.
 */
@Composable
fun KioskScaffold(
    topBar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
    ) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            topBar()
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                content = content,
            )
        }
    }
}

/**
 * The kiosk top bar (.tbar): back button or the brand mark, title in Poppins, status
 * pills on the right. [badge] shows the navy "BUS MODE" header badge (handbook §9.3).
 */
@Composable
fun KioskTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backLabel: String? = null,
    badge: String? = null,
    pills: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(KioskTokens.TopBar)
            .heightIn(min = 64.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (onBack != null) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(KioskTokens.Button)
                    .clickable(role = Role.Button, onClick = onBack)
                    .semantics { contentDescription = backLabel.orEmpty() },
                contentAlignment = Alignment.Center,
            ) { KioskIcon(R.drawable.ms_arrow_back) }
        } else {
            Icon(
                painterResource(R.drawable.brand_mark),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(width = 36.dp, height = 32.dp),
            )
        }
        Text(
            title,
            fontFamily = Poppins,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = pills,
        )
        if (badge != null) {
            Text(
                badge,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                letterSpacing = 1.sp,
                modifier = Modifier
                    .background(BrandColors.NightNavy, RoundedCornerShape(8.dp))
                    .border(1.dp, Color(0x59FFFFFF), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

enum class PillTone { NEUTRAL, OK, WARN, BAD }

/** A status pill in the top bar (.stat span): icon + words, coloured by tone. */
@Composable
fun StatPill(
    text: String,
    @DrawableRes icon: Int?,
    modifier: Modifier = Modifier,
    tone: PillTone = PillTone.NEUTRAL,
) {
    val (background, content) = when (tone) {
        PillTone.NEUTRAL -> KioskTokens.Pill to Color.White
        PillTone.OK -> KioskTokens.Pill to BrandColors.Mint
        PillTone.WARN -> BrandColors.Amber to BrandColors.NightNavy
        PillTone.BAD -> BrandColors.Error to Color.White
    }
    Row(
        modifier
            .background(background, RoundedCornerShape(8.dp))
            .padding(start = 8.dp, end = 11.dp, top = 6.dp, bottom = 6.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) KioskIcon(icon, size = 17.dp, tint = content)
        Text(text, color = content, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

private val pillClock = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Africa/Nairobi"))

/** The clock pill at the right of every top bar; Africa/Nairobi time (handbook §5). */
@Composable
fun ClockPill() {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(10_000)
        }
    }
    StatPill(pillClock.format(Instant.ofEpochMilli(now)), R.drawable.ms_schedule)
}

/** A rounded translucent panel (.panel). */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    padding: Dp = 18.dp,
    background: Color = KioskTokens.Panel,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(background)
            .padding(padding),
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
        content = content,
    )
}

/**
 * A [Panel] that fills the height it is given and scrolls when its content is taller
 * (short landscape screens). Unlike a plain scrolling column, [Grow] still works inside
 * it, so the main button stays at the bottom of the panel. Needs a bounded height: do not
 * put it inside another vertical scroll.
 */
@Composable
fun ScrollPanel(
    modifier: Modifier = Modifier,
    padding: Dp = 18.dp,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(KioskTokens.Panel),
    ) {
        val minHeight = maxHeight
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .then(if (minHeight != Dp.Infinity) Modifier.heightIn(min = minHeight) else Modifier)
                .padding(padding),
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            content = content,
        )
    }
}

/** Small grey caption above a panel's content (.lbl). */
@Composable
fun PanelLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, fontSize = 14.sp, color = KioskTokens.Muted, modifier = modifier)
}

enum class KioskButtonStyle { NEUTRAL, GO, YELLOW, WHITE, DANGER }

/**
 * Kiosk button (.tbtn): at least 64 dp tall, rounded, icon + words. [big] is the green
 * "go" size used for the one main action of a screen.
 */
@Composable
fun KioskButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    @DrawableRes trailingIcon: Int? = null,
    style: KioskButtonStyle = KioskButtonStyle.NEUTRAL,
    enabled: Boolean = true,
    big: Boolean = false,
) {
    val (background, content) = when (style) {
        KioskButtonStyle.NEUTRAL -> KioskTokens.Button to Color.White
        KioskButtonStyle.GO -> BrandColors.TwendeGreen to Color.White
        KioskButtonStyle.YELLOW -> BrandColors.BusYellow to BrandColors.NightNavy
        KioskButtonStyle.WHITE -> Color.White to BrandColors.NightNavy
        KioskButtonStyle.DANGER -> BrandColors.Error to Color.White
    }
    val shape = RoundedCornerShape(if (big) 24.dp else 20.dp)
    Row(
        modifier
            .heightIn(min = if (big) 80.dp else KioskTokens.MinTouch)
            .clip(shape)
            .background(if (enabled) background else KioskTokens.Button)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (enabled) content else Color.White
        val iconSize = if (big) 32.dp else 24.dp
        if (!enabled) KioskIcon(R.drawable.ms_lock, size = iconSize, tint = tint)
        if (icon != null) KioskIcon(icon, size = iconSize, tint = tint)
        Text(
            text,
            color = tint,
            fontFamily = if (big) Poppins else null,
            fontWeight = FontWeight.Bold,
            fontSize = if (big) 24.sp else 18.sp,
            lineHeight = if (big) 28.sp else 22.sp,
            textAlign = TextAlign.Center,
        )
        if (trailingIcon != null) KioskIcon(trailingIcon, size = iconSize, tint = tint)
    }
}

/** A tile on the field tools menu (.tool): coloured icon square, title, one line. */
@Composable
fun ToolTile(
    title: String,
    detail: String,
    @DrawableRes icon: Int,
    iconBackground: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = Color.White,
    enabled: Boolean = true,
    footer: String? = null,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(KioskTokens.PanelStrong)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.45f)
            .padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(iconBackground),
            contentAlignment = Alignment.Center,
        ) { KioskIcon(if (enabled) icon else R.drawable.ms_lock, size = 36.dp, tint = iconTint) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp)
            Text(detail, fontSize = 14.sp, color = KioskTokens.Muted, lineHeight = 19.sp)
            if (footer != null) {
                Text(footer, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = BrandColors.BusYellow)
            }
        }
    }
}

/** Round status icon (.ci): green check, amber warning, red cross. */
@Composable
fun StatusCircle(level: StatusLevel, modifier: Modifier = Modifier, size: Dp = 36.dp, @DrawableRes icon: Int = level.icon) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(level.color()),
        contentAlignment = Alignment.Center,
    ) { KioskIcon(icon, size = size * 0.6f, tint = level.onColor()) }
}

/**
 * One line of a check list (.crow): status circle, bold title, details. A bad row gets
 * a red outline (.badrow), so the problem stands out from the passes.
 */
@Composable
fun CheckItem(
    level: StatusLevel,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val bad = level == StatusLevel.BAD
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (bad) Color(0x2EE5484D) else Color(0x0FFFFFFF))
            .then(if (bad) Modifier.border(2.dp, BrandColors.Error, RoundedCornerShape(16.dp)) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = if (body == null && extra == null) Alignment.CenterVertically else Alignment.Top,
    ) {
        StatusCircle(level)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 22.sp)
            if (body != null) Text(body, fontSize = 16.sp, lineHeight = 21.sp)
            extra?.invoke(this)
        }
    }
}

/** The big round status icon at the top of a verdict panel (.bigic). */
@Composable
fun BigStatusIcon(level: StatusLevel, @DrawableRes icon: Int, modifier: Modifier = Modifier, size: Dp = 96.dp) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(level.color()),
        contentAlignment = Alignment.Center,
    ) { KioskIcon(icon, size = size * 0.58f, tint = level.onColor()) }
}

/** Label on the left, bold value on the right, thin rule under it (.kv). */
@Composable
fun KeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Color.White,
    divider: Boolean = true,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 9.dp)
                .semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The label wraps; the value never does, so a long Kiswahili label cannot
            // squeeze a number into a column of digits.
            Text(label, fontSize = 16.sp, color = KioskTokens.Muted, modifier = Modifier.weight(1f))
            Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = valueColor, softWrap = false, textAlign = TextAlign.End)
        }
        if (divider) HorizontalDivider(color = KioskTokens.Divider)
    }
}

/** A table cell for [MetricTable]; [level] colours a pass or fail figure and adds its icon. */
data class MetricCell(val text: String, val level: StatusLevel? = null)

/**
 * Figures table (.gtab): grey caps header, one row per measure. The first column is the
 * row label and takes the spare width.
 */
@Composable
fun MetricTable(
    header: List<String>,
    rows: List<List<MetricCell>>,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val size = if (large) 19.sp else 17.sp
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.padding(vertical = 8.dp, horizontal = 6.dp)) {
            header.forEachIndexed { i, h ->
                Text(
                    h.uppercase(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = KioskTokens.Faint,
                    modifier = if (i == 0) Modifier.weight(1.6f) else Modifier.weight(1f),
                )
            }
        }
        HorizontalDivider(color = KioskTokens.Divider)
        rows.forEach { row ->
            Row(
                Modifier
                    .padding(vertical = 9.dp, horizontal = 6.dp)
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                row.forEachIndexed { i, cell ->
                    Row(
                        if (i == 0) Modifier.weight(1.6f) else Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val color = cell.level?.textColor() ?: Color.White
                        Text(
                            cell.text,
                            fontSize = size,
                            color = color,
                            fontWeight = if (cell.level != null) FontWeight.Bold else FontWeight.Normal,
                        )
                        if (cell.level == StatusLevel.BAD || cell.level == StatusLevel.OK) {
                            KioskIcon(if (cell.level == StatusLevel.BAD) R.drawable.ms_cancel else R.drawable.ms_check_circle, size = 18.dp, tint = color)
                        }
                    }
                }
            }
            HorizontalDivider(color = KioskTokens.Divider)
        }
    }
}

/** Countdown ring (.ring): [progress] 0..1 of the arc filled in [color]. */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 220.dp,
    color: Color = BrandColors.Mint,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 18.dp.toPx()
            val inset = stroke / 2
            val arcSize = androidx.compose.ui.geometry.Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(Color(0x29FFFFFF), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            drawArc(
                color,
                -90f,
                360f * progress.coerceIn(0f, 1f),
                false,
                Offset(inset, inset),
                arcSize,
                style = Stroke(stroke, cap = StrokeCap.Butt),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { Box(content = content) }
    }
}

/** A count tile (.counts .cn): icon, big number, small words under it. */
@Composable
fun CountTile(
    value: String,
    label: String,
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x14FFFFFF))
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        val number: @Composable () -> Unit = {
            Text(value, fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 34.sp)
            Text(label, fontSize = 13.sp, color = KioskTokens.Muted, maxLines = 2)
        }
        // Narrow tiles (three across on a small screen) stack the icon above the number so
        // the label keeps whole words.
        if (maxWidth < 150.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                KioskIcon(icon, size = 24.dp, tint = Color(0xD9FFFFFF))
                number()
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                KioskIcon(icon, size = 32.dp, tint = Color(0xD9FFFFFF))
                Column { number() }
            }
        }
    }
}

/** One choice in a set of large option tiles (.opt); selected is yellow. */
@Composable
fun ChoiceTile(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
) {
    Column(
        modifier
            .heightIn(min = KioskTokens.MinTouch)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) BrandColors.BusYellow else Color(0x1AFFFFFF))
            .then(if (selected) Modifier.border(3.dp, Color(0x59FFC72C), RoundedCornerShape(20.dp)) else Modifier)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        val color = if (selected) BrandColors.NightNavy else Color.White
        if (icon != null) KioskIcon(icon, tint = color, size = 28.dp)
        Text(text, color = color, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center)
    }
}

/** An inline message with an icon, e.g. a problem under a form (.inl). */
@Composable
fun InlineNote(
    text: String,
    level: StatusLevel?,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = level?.icon,
) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        val color = level?.textColor() ?: KioskTokens.Muted
        if (icon != null) KioskIcon(icon, size = 20.dp, tint = color, modifier = Modifier.padding(top = 1.dp))
        Text(text, color = color, fontSize = 15.sp, lineHeight = 20.sp)
    }
}

/** Fills the remaining space in a Column or Row. */
@Composable
fun ColumnScope.Grow() = Spacer(Modifier.weight(1f))

@Composable
fun RowScope.Grow() = Spacer(Modifier.weight(1f))

@Preview(widthDp = 1000, heightDp = 640)
@Composable
private fun KioskPreview() {
    TotoTwendeKioskTheme {
        KioskScaffold(
            topBar = {
                KioskTopBar(title = "Field tools", badge = "BUS MODE") {
                    StatPill("GPS 3 m", R.drawable.ms_my_location, tone = PillTone.OK)
                    StatPill("NFC off", R.drawable.ms_nfc, tone = PillTone.BAD)
                    ClockPill()
                }
            },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ToolTile("GPS accuracy test", "2 minutes standing still.", R.drawable.ms_my_location, BrandColors.TwendeGreen, {}, Modifier.weight(1f))
                ToolTile(
                    "Record a route",
                    "Mark each stop.",
                    R.drawable.ms_route,
                    BrandColors.BusYellow,
                    {},
                    Modifier.weight(1f),
                    iconTint = BrandColors.NightNavy,
                )
            }
            CheckItem(StatusLevel.BAD, "NFC is OFF", body = "Cards cannot be read.")
            KioskButton("Check again", {}, Modifier.widthIn(max = 400.dp).width(400.dp), icon = R.drawable.ms_refresh, style = KioskButtonStyle.GO, big = true)
        }
    }
}
