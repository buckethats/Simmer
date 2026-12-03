package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SimmerLightColorScheme = lightColorScheme(
    primary = SageAccent,
    onPrimary = PureWhite,
    primaryContainer = SageContainer,
    onPrimaryContainer = SageDark,
    secondary = TerracottaWarm,
    onSecondary = PureWhite,
    secondaryContainer = TerracottaContainer,
    onSecondaryContainer = InkCharcoal,
    tertiary = SageDark,
    onTertiary = PureWhite,
    background = WarmCream,
    onBackground = InkCharcoal,
    surface = PureWhite,
    onSurface = InkCharcoal,
    surfaceVariant = WarmOatmeal,
    onSurfaceVariant = MutedTaupe,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = WarmCream,
    surfaceContainer = WarmOatmeal,
    surfaceContainerHigh = WarmStone,
    outline = WarmStone,
    outlineVariant = WarmStone,
    error = SoftRose,
    onError = PureWhite,
    errorContainer = SoftRoseContainer,
    onErrorContainer = SoftRose
)

private val SimmerDarkColorScheme = darkColorScheme(
    primary = SageLight,
    onPrimary = DarkEspresso,
    primaryContainer = SageDarkContainer,
    onPrimaryContainer = LightSandText,
    secondary = TerracottaWarm,
    onSecondary = PureWhite,
    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = LightSandText,
    background = DarkEspresso,
    onBackground = LightSandText,
    surface = DarkSurface,
    onSurface = LightSandText,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = MutedSandText,
    surfaceContainerLowest = DarkEspresso,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceVariant,
    surfaceContainerHigh = DarkBorder,
    outline = DarkBorder,
    outlineVariant = DarkBorder,
    error = SoftRose,
    onError = PureWhite,
    errorContainer = DarkSurfaceVariant,
    onErrorContainer = SoftRose
)

val SimmerShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SimmerTheme(
    themeMode: String = "system",
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) SimmerDarkColorScheme else SimmerLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SimmerTypography,
        shapes = SimmerShapes,
        content = content
    )
}
