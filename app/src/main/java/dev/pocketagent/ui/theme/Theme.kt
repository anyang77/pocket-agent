package dev.pocketagent.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val DarkColors = darkColorScheme(
    primary = Color(0xFFBCC8FF),
    onPrimary = Color(0xFF202D64),
    primaryContainer = Color(0xFF2D3659),
    onPrimaryContainer = Color(0xFFE3E7FF),
    secondary = Color(0xFFC0C4D5),
    onSecondary = Color(0xFF2A2E3D),
    secondaryContainer = Color(0xFF303441),
    onSecondaryContainer = Color(0xFFE3E5F0),
    tertiary = Color(0xFFECC78B),
    onTertiary = Color(0xFF3A280A),
    tertiaryContainer = Color(0xFF503C22),
    onTertiaryContainer = Color(0xFFFFDDB0),
    background = Color(0xFF101216),
    onBackground = Color(0xFFF1F2F6),
    surface = Color(0xFF1A1C22),
    onSurface = Color(0xFFF1F2F6),
    surfaceVariant = Color(0xFF242731),
    onSurfaceVariant = Color(0xFFBFC3D0),
    outline = Color(0xFF858998),
    outlineVariant = Color(0xFF383B46),
    surfaceDim = Color(0xFF101216),
    surfaceBright = Color(0xFF343741),
    surfaceContainerLowest = Color(0xFF0C0D11),
    surfaceContainerLow = Color(0xFF15171C),
    surfaceContainer = Color(0xFF1D1F26),
    surfaceContainerHigh = Color(0xFF252830),
    surfaceContainerHighest = Color(0xFF2C2F39),
    surfaceTint = Color(0xFFBCC8FF),
    inverseSurface = Color(0xFFE6E7EF),
    inverseOnSurface = Color(0xFF252830),
    inversePrimary = Color(0xFF45569D),
    errorContainer = Color(0xFF492923),
    onErrorContainer = Color(0xFFFFDAD5),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

private val AppTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.45).sp,
        fontWeight = FontWeight.SemiBold,
    ),
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleLarge = TextStyle(
        fontSize = 21.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.25).sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontSize = 17.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontSize = 16.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Medium,
    ),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF45569D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3E8FC),
    onPrimaryContainer = Color(0xFF293A77),
    secondary = Color(0xFF565D72),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE7E9F1),
    onSecondaryContainer = Color(0xFF343B50),
    tertiary = Color(0xFF775321),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE8CB),
    onTertiaryContainer = Color(0xFF422C0C),
    background = Color(0xFFF6F7FA),
    onBackground = Color(0xFF1C2130),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C2130),
    surfaceVariant = Color(0xFFEBEDF4),
    onSurfaceVariant = Color(0xFF505768),
    outline = Color(0xFF71788A),
    outlineVariant = Color(0xFFD9DDE7),
    surfaceDim = Color(0xFFE6E8EF),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F4F8),
    surfaceContainer = Color(0xFFEFF1F6),
    surfaceContainerHigh = Color(0xFFE9EBF2),
    surfaceContainerHighest = Color(0xFFE1E4ED),
    surfaceTint = Color(0xFF45569D),
    inverseSurface = Color(0xFF2B3040),
    inverseOnSurface = Color(0xFFF0F1F7),
    inversePrimary = Color(0xFFBCC8FF),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK,
    ;

    companion object {
        fun fromStorage(value: String?): ThemePreference =
            entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

@Composable
fun isDarkTheme(preference: ThemePreference): Boolean = when (preference) {
    ThemePreference.SYSTEM -> isSystemInDarkTheme()
    ThemePreference.LIGHT -> false
    ThemePreference.DARK -> true
}

@Composable
fun PocketAgentTheme(
    preference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit,
) {
    val darkTheme = isDarkTheme(preference)
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
