package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val JarvisColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = OledBlack,
    primaryContainer = ColorTokens.CyanContainer,
    onPrimaryContainer = IceCyan,
    secondary = EmeraldVerified,
    onSecondary = OledBlack,
    secondaryContainer = ColorTokens.EmeraldContainer,
    onSecondaryContainer = EmeraldVerified,
    tertiary = AmberWarning,
    onTertiary = OledBlack,
    error = CrimsonAlert,
    onError = OledBlack,
    background = OledBlack,
    onBackground = TextPrimary,
    surface = AbyssNavy,
    onSurface = TextPrimary,
    surfaceVariant = DeepPanel,
    onSurfaceVariant = TextSecondary,
    outline = BorderCyan,
    outlineVariant = BorderSubtle
)

private object ColorTokens {
    val CyanContainer = androidx.compose.ui.graphics.Color(0xFF062C3C)
    val EmeraldContainer = androidx.compose.ui.graphics.Color(0xFF072B22)
}

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JarvisColorScheme,
        typography = JarvisTypography,
        shapes = JarvisShapes,
        content = content
    )
}
