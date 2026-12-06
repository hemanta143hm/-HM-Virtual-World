package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val HmDarkColorScheme = darkColorScheme(
    primary = SaffronGold,
    onPrimary = IndigoNight,
    primaryContainer = SaffronDeep,
    onPrimaryContainer = TextPrimaryDark,
    secondary = TealBazaar,
    onSecondary = IndigoNight,
    secondaryContainer = IndigoCard,
    onSecondaryContainer = TealBright,
    tertiary = RoyalPurple,
    onTertiary = TextPrimaryDark,
    background = IndigoNight,
    onBackground = TextPrimaryDark,
    surface = IndigoSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = IndigoCard,
    onSurfaceVariant = TextSecondaryDark,
    outline = IndigoBorder,
    error = CoralCrimson,
    onError = TextPrimaryDark
)

private val HmLightColorScheme = lightColorScheme(
    primary = SaffronDeep,
    onPrimary = LightSurface,
    primaryContainer = LightCard,
    onPrimaryContainer = TextPrimaryLight,
    secondary = TealBazaar,
    onSecondary = LightSurface,
    tertiary = RoyalPurple,
    background = LightBg,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightCard,
    onSurfaceVariant = TextSecondaryLight,
    error = CoralCrimson
)

val HmShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp)
)

@Composable
fun HmWorldTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) HmDarkColorScheme else HmLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = HmTypography,
        shapes = HmShapes,
        content = content
    )
}
