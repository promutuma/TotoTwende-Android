package com.eelam.tototwende.feature.onboarding

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.designsystem.Poppins
import com.eelam.tototwende.core.designsystem.TotoTwendeKioskTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.eelam.tototwende.core.designsystem.R as DsR

/** The logo layers' shared viewport (core/designsystem/tools/split_dark_logo.py). */
private const val LOGO_ASPECT = 739f / 164f

/** Centre of the smiling bus inside that viewport, as fractions. */
private const val BUS_CENTER_X = 99f / 739f
private const val BUS_CENTER_Y = 0.5f

/**
 * Opening animation, after the system splash (which shows the app icon). The smiling bus
 * pops in where the splash icon was, its two NFC tap waves light up one after the other
 * (the tap is the heart of the product), then it slides into place as the name appears,
 * and the tagline follows. About 2 s; a tap skips it.
 *
 * Brand guide §6: the logo is only faded, moved and scaled evenly, never rotated,
 * stretched or retyped. Light on purpose (a few float animations) for low-end phones
 * (notes §07 3.2). With animations turned off in Android settings it shows the logo and
 * moves on.
 */
@Composable
fun IntroScreen(onFinished: () -> Unit) {
    val reducedMotion = rememberReducedMotion()
    val busAlpha = remember { Animatable(0f) }
    val busScale = remember { Animatable(0.6f) }
    val innerWave = remember { Animatable(0f) }
    val outerWave = remember { Animatable(0f) }
    // 1 = bus centred on screen (where the splash icon was), 0 = bus in its logo place.
    val centring = remember { Animatable(1f) }
    val wordmark = remember { Animatable(0f) }
    val tagline = remember { Animatable(0f) }

    var finished by rememberSaveable { mutableStateOf(false) }
    val latestOnFinished by rememberUpdatedState(onFinished)
    val finish = {
        if (!finished) {
            finished = true
            latestOnFinished()
        }
    }

    LaunchedEffect(Unit) {
        if (reducedMotion) {
            listOf(busAlpha, busScale, innerWave, outerWave, wordmark, tagline).forEach { it.snapTo(1f) }
            centring.snapTo(0f)
            delay(700)
            finish()
            return@LaunchedEffect
        }
        coroutineScope {
            launch { busAlpha.animateTo(1f, tween(250)) }
            launch { busScale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow)) }
            launch {
                delay(320)
                innerWave.animateTo(1f, tween(180))
            }
            launch {
                delay(500)
                outerWave.animateTo(1f, tween(180))
            }
            launch {
                delay(750)
                centring.animateTo(0f, tween(550, easing = FastOutSlowInEasing))
            }
            launch {
                delay(900)
                wordmark.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
            }
            launch {
                delay(1250)
                tagline.animateTo(1f, tween(400))
            }
        }
        // One more tap, then on to the next screen.
        innerWave.animateTo(0.25f, tween(140))
        outerWave.animateTo(0.25f, tween(140))
        innerWave.animateTo(1f, tween(160))
        outerWave.animateTo(1f, tween(160))
        delay(450)
        finish()
    }

    val skipLabel = stringResource(R.string.intro_skip)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(BrandColors.NightNavy)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = skipLabel,
                onClick = finish,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val logoWidth = min(maxWidth * 0.8f, 560.dp)
        val logoHeight = logoWidth / LOGO_ASPECT
        val logoWidthPx = with(LocalDensity.current) { logoWidth.toPx() }
        val slidePx = with(LocalDensity.current) { 24.dp.toPx() }
        val logoDescription = stringResource(R.string.intro_logo_description)

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(28.dp)) {
            Box(Modifier.size(logoWidth, logoHeight).semantics { contentDescription = logoDescription }) {
                val markLayer = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        translationX = (0.5f - BUS_CENTER_X) * logoWidthPx * centring.value
                        scaleX = busScale.value
                        scaleY = busScale.value
                        transformOrigin = TransformOrigin(BUS_CENTER_X, BUS_CENTER_Y)
                        alpha = busAlpha.value
                    }
                LogoLayer(DsR.drawable.logo_dark_bus, markLayer)
                LogoLayer(DsR.drawable.logo_dark_wave_inner, markLayer.graphicsLayer { alpha = innerWave.value })
                LogoLayer(DsR.drawable.logo_dark_wave_outer, markLayer.graphicsLayer { alpha = outerWave.value })
                LogoLayer(
                    DsR.drawable.logo_dark_wordmark,
                    Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            alpha = wordmark.value
                            translationX = (1f - wordmark.value) * slidePx
                        },
                )
            }
            Text(
                stringResource(R.string.intro_tagline),
                fontFamily = Poppins,
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
                color = BrandColors.BusYellow,
                modifier = Modifier.graphicsLayer {
                    alpha = tagline.value
                    translationY = (1f - tagline.value) * slidePx / 2
                },
            )
        }
    }
}

@Composable
private fun LogoLayer(drawable: Int, modifier: Modifier) {
    Image(painterResource(drawable), contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier)
}

/** True when the user turned animations off (Settings › Accessibility › Remove animations). */
@Composable
internal fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

@Preview(widthDp = 1000, heightDp = 640)
@Composable
private fun IntroPreview() {
    TotoTwendeKioskTheme { IntroScreen(onFinished = {}) }
}
