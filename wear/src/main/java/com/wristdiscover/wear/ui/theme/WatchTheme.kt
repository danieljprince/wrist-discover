package com.wristdiscover.wear.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Shapes

private val ExpressiveColorScheme = ColorScheme(
    primary = Color(0xFF8CCBFF),
    onPrimary = Color(0xFF002E4F),
    primaryContainer = Color(0xFF134873),
    onPrimaryContainer = Color(0xFFCDE7FF),
    secondary = Color(0xFF9BEAC9),
    onSecondary = Color(0xFF003828),
    secondaryContainer = Color(0xFF184F3C),
    onSecondaryContainer = Color(0xFFC3F7E1),
    tertiary = Color(0xFFFFC18A),
    onTertiary = Color(0xFF4B2500),
    tertiaryContainer = Color(0xFF6B3908),
    onTertiaryContainer = Color(0xFFFFDFC3),
    surfaceContainerLow = Color(0xFF11161E),
    surfaceContainer = Color(0xFF181F2A),
    surfaceContainerHigh = Color(0xFF212B3A),
    onSurface = Color(0xFFF0F4FA),
    onSurfaceVariant = Color(0xFFABB7C9),
    outline = Color(0xFF4A5669),
    outlineVariant = Color(0xFF2F3947),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF0F4FA),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun WristDiscoverWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ExpressiveColorScheme,
        shapes = ExpressiveShapes,
        content = content
    )
}
