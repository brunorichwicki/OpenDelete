package com.opendelete.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object OdColors {
    val Delete = Color(0xFFEF4444)
    val Keep = Color(0xFF10B981)
    val Muted = Color(0xFF9CA3AF)
    val Panel = Color(0xFF121212)
    val PanelBorder = Color(0xFF262626)
}

@Composable
fun OpenDeleteTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = OdColors.Keep,
            onPrimary = Color.Black,
            secondary = OdColors.Keep,
            background = Color.Black,
            onBackground = Color.White,
            surface = Color.Black,
            onSurface = Color.White,
            surfaceVariant = OdColors.Panel,
            onSurfaceVariant = Color(0xFFBDBDBD),
            error = OdColors.Delete
        ),
        content = content
    )
}
