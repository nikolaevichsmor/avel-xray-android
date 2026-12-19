package io.github.nikolaevichsmor.avel.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

@Immutable
data class AvelStatusColors(
    val connected: Color,
    val disconnected: Color,
    val warning: Color,
)

val LocalAvelStatusColors = staticCompositionLocalOf {
    AvelStatusColors(
        connected = Color(0xFF1E7D3F),
        disconnected = Color(0xFF74777F),
        warning = Color(0xFF9A6700),
    )
}

private val LightStatusColors = AvelStatusColors(
    connected = Color(0xFF1E7D3F),
    disconnected = Color(0xFF74777F),
    warning = Color(0xFF9A6700),
)

private val DarkStatusColors = AvelStatusColors(
    connected = Color(0xFF6BD089),
    disconnected = Color(0xFF8E9199),
    warning = Color(0xFFE5B558),
)

private val GraphiteDarkColorScheme = darkColorScheme(
    primary = Color(0xFFD0D5E2),
    onPrimary = Color(0xFF1A1D24),
    primaryContainer = Color(0xFF313641),
    onPrimaryContainer = Color(0xFFE8ECF4),
    secondary = Color(0xFFBFC5D2),
    onSecondary = Color(0xFF232730),
    secondaryContainer = Color(0xFF2B2F38),
    onSecondaryContainer = Color(0xFFDDE1EB),
    background = Color(0xFF111317),
    onBackground = Color(0xFFE4E6EB),
    surface = Color(0xFF111317),
    onSurface = Color(0xFFE4E6EB),
    onSurfaceVariant = Color(0xFF9EA3AE),
    surfaceContainerLowest = Color(0xFF0C0E12),
    surfaceContainerLow = Color(0xFF171A20),
    surfaceContainer = Color(0xFF1B1E25),
    surfaceContainerHigh = Color(0xFF242831),
    surfaceContainerHighest = Color(0xFF2D323D),
    outline = Color(0xFF565B66),
    outlineVariant = Color(0xFF2E323C),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
)

private val GraphiteLightColorScheme = lightColorScheme(
    primary = Color(0xFF242934),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE1E5EE),
    onPrimaryContainer = Color(0xFF151820),
    secondary = Color(0xFF4D5361),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4E7EE),
    onSecondaryContainer = Color(0xFF1D212A),
    background = Color(0xFFF6F7F9),
    onBackground = Color(0xFF191C22),
    surface = Color(0xFFF6F7F9),
    onSurface = Color(0xFF191C22),
    onSurfaceVariant = Color(0xFF5A606B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F2F5),
    surfaceContainer = Color(0xFFEAEDF2),
    surfaceContainerHigh = Color(0xFFE3E6EC),
    surfaceContainerHighest = Color(0xFFDCE0E7),
    outline = Color(0xFF747984),
    outlineVariant = Color(0xFFC8CDD6),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

private val AvelTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.15.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
)

private val AvelShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AvelTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    amoledBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> GraphiteDarkColorScheme
        else -> GraphiteLightColorScheme
    }
    val surfacedScheme = if (darkTheme && amoledBlack) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0C),
            surfaceContainer = Color(0xFF101012),
            surfaceContainerHigh = Color(0xFF18181B),
            surfaceContainerHighest = Color(0xFF222226),
        )
    } else {
        baseScheme
    }
    // Android MONOCHROMATIC dynamic dark palettes keep secondaryContainer/primaryContainer very close
    // to surfaceContainerHigh, making selected tabs, chips, and segmented buttons blend into the background.
    val colorScheme = if (darkTheme) {
        val bgRef = surfacedScheme.surfaceContainerHigh
        val boostSecondary = abs(surfacedScheme.secondaryContainer.luminance() - bgRef.luminance()) < 0.08f
        val boostPrimary = abs(surfacedScheme.primaryContainer.luminance() - bgRef.luminance()) < 0.08f
        if (boostSecondary || boostPrimary) {
            surfacedScheme.copy(
                secondaryContainer = if (boostSecondary) {
                    lerp(surfacedScheme.surfaceContainerHighest, surfacedScheme.primary, 0.30f)
                } else {
                    surfacedScheme.secondaryContainer
                },
                onSecondaryContainer = if (boostSecondary) Color.White else surfacedScheme.onSecondaryContainer,
                primaryContainer = if (boostPrimary) {
                    lerp(surfacedScheme.surfaceContainerHighest, surfacedScheme.primary, 0.34f)
                } else {
                    surfacedScheme.primaryContainer
                },
                onPrimaryContainer = if (boostPrimary) Color.White else surfacedScheme.onPrimaryContainer,
            )
        } else {
            surfacedScheme
        }
    } else {
        surfacedScheme
    }
    val statusColors = if (darkTheme) DarkStatusColors else LightStatusColors

    CompositionLocalProvider(LocalAvelStatusColors provides statusColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.standard(),
            typography = AvelTypography,
            shapes = AvelShapes,
            content = content,
        )
    }
}
