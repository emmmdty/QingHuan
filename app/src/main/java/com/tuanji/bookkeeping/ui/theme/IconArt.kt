package com.tuanji.bookkeeping.ui.theme

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.PathParser

internal class IconArt(
    val group: String,
    val keywords: String,
    private val silhouette: String,
    private val accessory: String,
    private val shine: String,
    private val detail: String
) {
    // Geometry is immutable after parsing and shared by all badges and theme variants.
    val paths by lazy {
        listOf(silhouette, accessory, shine, detail).map { data ->
            if (data.isEmpty()) null else PathParser.createPathFromPathData(data)?.asComposePath()
        }
    }
}

@Composable
internal fun LayeredMotif(
    key: String,
    base: Color,
    diameter: Dp,
    @Suppress("UNUSED_PARAMETER") style: IconBadgeStyle = LocalTuanJiDesign.current.iconBadgeStyle
) {
    val design = LocalTuanJiDesign.current
    val art = iconNames[key]?.let(iconArt::get)
    if (art == null || key == "pending_help") {
        Icon(
            Icons.Rounded.HelpOutline,
            null,
            tint = design.iconBadgeTint,
            modifier = Modifier.size(diameter * 0.58f)
        )
        return
    }
    val (body, accent, enamel, engraving) = art.paths
    val main = design.iconMotifMainOverride?.let { override ->
        if (design.iconMotifMainBlend >= 1f) override else lerp(base, override, design.iconMotifMainBlend)
    } ?: base
    val trim = design.iconMotifTrimColor ?: lerp(base, Color.White, 0.32f)
    Spacer(Modifier.size(diameter * 0.73f).drawWithCache {
        val factor = size.minDimension / 24f
        val ink = lerp(main, Color.Black, 0.47f)
        val outline = Stroke(width = 0.55f, join = StrokeJoin.Round)
        val line = Stroke(width = 1.55f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun glaze(c: Color) = Brush.verticalGradient(
            listOf(lerp(c, Color.White, 0.54f), c, lerp(c, Color.Black, 0.29f)), 1f, 22f
        )
        val fill = glaze(main)
        val highlight = glaze(trim)
        onDrawBehind {
            scale(factor, factor, Offset.Zero) {
                fun layer(path: Path?, brush: Brush) {
                    if (path == null) return
                    translate(0.25f, 1.05f) { drawPath(path, ink.copy(alpha = 0.68f)) }
                    drawPath(path, brush)
                    drawPath(path, ink.copy(alpha = 0.6f), style = outline)
                }
                layer(body, fill)
                layer(accent, highlight)
                if (enamel != null) drawPath(enamel, Color.White.copy(alpha = 0.92f), style = line)
                if (engraving != null) drawPath(engraving, ink, style = line)
            }
        }
    })
}

