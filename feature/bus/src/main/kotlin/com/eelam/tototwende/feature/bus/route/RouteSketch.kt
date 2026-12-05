package com.eelam.tototwende.feature.bus.route

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.eelam.tototwende.core.designsystem.BrandColors
import com.eelam.tototwende.core.model.GeoPoint
import kotlin.math.cos
import kotlin.math.max

/**
 * The route drawn to scale on a plain map-coloured card (mockups T23, T24, .mapbox),
 * without map tiles: the map provider is not chosen yet (notes §13 Q13; the mockups
 * name MapLibre). Enough to see the line grow and to spot a broken recording before
 * leaving the bus. [overlay] draws on top, e.g. the red REC pill.
 */
@Composable
fun RouteSketch(
    shape: List<GeoPoint>,
    stops: List<GeoPoint>,
    description: String,
    modifier: Modifier = Modifier,
    lineColor: Color = BrandColors.TwendeGreen,
    position: GeoPoint? = null,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(BrandColors.MapLand),
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description },
        ) {
            // Faint street grid so the card reads as a map, not an empty box.
            val gridStep = 64.dp.toPx()
            var x = gridStep / 2
            while (x < size.width) {
                drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), strokeWidth = 8.dp.toPx())
                x += gridStep * 2
            }
            var gy = gridStep / 2
            while (gy < size.height) {
                drawLine(Color.White, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 8.dp.toPx())
                gy += gridStep * 2
            }

            val all = shape + stops + listOfNotNull(position)
            if (all.isEmpty()) return@Canvas
            val cosLat = cos(Math.toRadians(all.first().lat))
            val xs = all.map { it.lng * cosLat }
            val ys = all.map { it.lat }
            val minX = xs.min()
            val minY = ys.min()
            // At least ~200 m across, so the first few metres do not fill the card.
            val span = max(max(xs.max() - minX, ys.max() - minY), 0.002)
            val pad = 36.dp.toPx()
            val scale = (minOf(size.width, size.height) - 2 * pad) / span
            val offsetX = (size.width - (xs.max() - minX) * scale) / 2
            val offsetY = (size.height - (ys.max() - minY) * scale) / 2
            fun project(p: GeoPoint) = Offset(
                x = (offsetX + (p.lng * cosLat - minX) * scale).toFloat(),
                y = (size.height - offsetY - (p.lat - minY) * scale).toFloat(),
            )

            if (shape.size >= 2) {
                val path = Path()
                shape.forEachIndexed { i, p ->
                    val o = project(p)
                    if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                }
                drawPath(path, lineColor, style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            stops.forEach {
                val c = project(it)
                drawCircle(BrandColors.BusYellow, radius = 9.dp.toPx(), center = c)
                drawCircle(BrandColors.NightNavy, radius = 9.dp.toPx(), center = c, style = Stroke(3.dp.toPx()))
            }
            if (position != null) {
                val c = project(position)
                drawCircle(BrandColors.TwendeGreen.copy(alpha = 0.3f), radius = 18.dp.toPx(), center = c)
                drawCircle(BrandColors.TwendeGreen, radius = 10.dp.toPx(), center = c)
                drawCircle(Color.White, radius = 10.dp.toPx(), center = c, style = Stroke(4.dp.toPx()))
            } else if (shape.isNotEmpty()) {
                drawCircle(BrandColors.TwendeGreen, radius = 9.dp.toPx(), center = project(shape.first()))
                drawCircle(BrandColors.Error, radius = 9.dp.toPx(), center = project(shape.last()))
            }
        }
        overlay()
    }
}
