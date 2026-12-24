package com.lensscan.app.ui.theme

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer

/** What is behind every screen in the glass styles: a calm dark colour with a faint light from the top corner, and nothing else. */
@Composable
fun Backdrop(style: AppStyle, modifier: Modifier = Modifier.fillMaxSize()) {
    val aurora = style == AppStyle.AURORA
    // Still, and kept in its own layer: drawn once for the screen's size, never again while you scroll or move.
    Spacer(
        modifier.graphicsLayer().drawWithCache {
            val base = Brush.verticalGradient(if (aurora) listOf(Color(0xFF16112F), Color(0xFF0B0A1C)) else listOf(Color(0xFF0C222A), Color(0xFF07141A)))
            val tint = if (aurora) Color(0xFF3D2670) else Color(0xFF1F5A5A)
            val light = Brush.radialGradient(
                listOf(tint, tint.copy(alpha = 0.45f), tint.copy(alpha = 0f)), Offset(size.width * if (aurora) 0.8f else 0.2f, -size.height * 0.04f), maxOf(size.width, size.height * 0.5f).coerceAtLeast(1f),
            )
            onDrawBehind {
                drawRect(base)
                drawRect(light)
            }
        },
    )
}
