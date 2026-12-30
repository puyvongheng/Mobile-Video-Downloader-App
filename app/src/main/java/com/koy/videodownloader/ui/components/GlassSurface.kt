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

/**
 * Clean elevated panel modifier matching PlayTube's crisp flat rounded cards
 * in both OLED dark mode and pure white light mode.
 */
@Composable
fun Modifier.glassPanel(
    shape: Shape = RoundedCornerShape(18.dp),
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
    shape: Shape = RoundedCornerShape(18.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier.glassPanel(shape = shape),
        content = content,
    )
}

/**
 * Crisp solid background matching PlayTube's pure dark (#0A0A0C) and pure white (#FFFFFF) surfaces.
 */
@Composable
fun GlassAmbientBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        content = content,
    )
}

@Composable
fun glassNavSurfaceColor(): Color {
    val isDark = MaterialTheme.colorScheme.background.red < 0.25f
    return if (isDark) Color(0xFF0E0E11) else Color(0xFFFFFFFF)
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
