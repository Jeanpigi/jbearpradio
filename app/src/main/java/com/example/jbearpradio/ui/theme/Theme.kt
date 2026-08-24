package com.example.jbearpradio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val RadioColorScheme = darkColorScheme(
    primary = RadioRed,
    onPrimary = androidx.compose.ui.graphics.Color.White,
    secondary = RadioGrey,
    background = BackgroundDark,
    surface = SurfaceDark,
    onBackground = androidx.compose.ui.graphics.Color.White,
    onSurface = androidx.compose.ui.graphics.Color.White,
    error = androidx.compose.ui.graphics.Color(0xFFCF6679)
)

@Composable
fun JbearpRadioTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = RadioColorScheme,
        typography = Typography,
        content = content
    )
}
