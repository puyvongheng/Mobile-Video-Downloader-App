package com.koy.videodownloader.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.koy.videodownloader.ui.theme.KoyGlassDarkBorderBottom
import com.koy.videodownloader.ui.theme.KoyGlassDarkBorderTop
import com.koy.videodownloader.ui.theme.KoyGlassDarkSurface
import com.koy.videodownloader.ui.theme.KoyGlassLightBorderBottom
import com.koy.videodownloader.ui.theme.KoyGlassLightBorderTop
import com.koy.videodownloader.ui.theme.KoyGlassLightSurface
import com.koy.videodownloader.ui.theme.KoyPrimary
import com.koy.videodownloader.ui.theme.KoySecondary

/**
 * Lightweight frosted-glass modifier with a luminous vertical hairline rim.
 * Uses pure translucent fills and gradients instead of expensive per-card RenderEffect
 * blurs so 120Hz scrolling stays silky smooth on mid-range Android devices.
 */
@Composable
fun Modifier.glassPanel(
    shape: Shape = RoundedCornerShape(20.dp),
    borderWidth: Dp = 1.dp,
    darkSurfaceOverride: Color? = null,
): Modifier {
    val isDark = MaterialTheme.colorScheme.background.red < 0.25f || isSystemInDarkTheme() && MaterialTheme.colorScheme.background.red < 0.5f
    val fillColor = if (isDark) {
        darkSurfaceOverride ?: KoyGlassDarkSurface
    } else {
        KoyGlassLightSurface
    }
    val borderBrush = Brush.verticalGradient(
        if (isDark) {
            listOf(KoyGlassDarkBorderTop, KoyGlassDarkBorderBottom)
        } else {
            listOf(KoyGlassLightBorderTop, KoyGlassLightBorderBottom)
        },
    )
    return this
        .clip(shape)
        .background(fillColor, shape)
        .border(BorderStroke(borderWidth, borderBrush), shape)
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier.glassPanel(shape = shape),
        content = content,
    )
}

/**
 * Subtle ambient mesh backdrop behind the app root so translucent glass cards,
 * pills, and the floating glass bottom nav bar visibly catch soft color depth.
 */
@Composable
fun GlassAmbientBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val bg = MaterialTheme.colorScheme.background
    val isDark = bg.red < 0.25f
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        KoyPrimary.copy(alpha = if (isDark) 0.11f else 0.08f),
                        Color.Transparent,
                    ),
                    radius = 900f,
                ),
            )
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        KoySecondary.copy(alpha = if (isDark) 0.10f else 0.04f),
                    ),
                ),
            ),
        content = content,
    )
}

@Composable
fun glassNavSurfaceColor(): Color {
    val isDark = MaterialTheme.colorScheme.background.red < 0.25f
    return if (isDark) Color(0xCC181B22) else Color(0xE0FFFFFF)
}

@Composable
fun glassBorderBrush(): Brush {
    val isDark = MaterialTheme.colorScheme.background.red < 0.25f
    return Brush.verticalGradient(
        if (isDark) {
            listOf(KoyGlassDarkBorderTop, KoyGlassDarkBorderBottom)
        } else {
            listOf(KoyGlassLightBorderTop, KoyGlassLightBorderBottom)
        },
    )
}
