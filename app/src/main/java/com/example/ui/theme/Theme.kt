package com.example.ui.theme

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val MediCareLightColorScheme = lightColorScheme(
    primary = NavyPrimary,
    onPrimary = Color.White,
    primaryContainer = NavyContainer,
    onPrimaryContainer = OnNavyContainer,
    secondary = TealSecondary,
    onSecondary = Color.White,
    secondaryContainer = TealContainer,
    onSecondaryContainer = OnTealContainer,
    tertiary = EmeraldAccent,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = OnEmeraldContainer,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = StatusDanger,
    onError = Color.White,
    errorContainer = StatusDangerContainer,
    onErrorContainer = StatusOnDangerContainer
)

private val MediCareDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkSuccessContainer,
    onTertiaryContainer = DarkOnSuccessContainer,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = Color(0xFFFCA5A5),
    onError = Color(0xFF450A0A),
    errorContainer = DarkDangerContainer,
    onErrorContainer = DarkOnDangerContainer
)

data class SemanticColors(
    val danger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val purple: Color,
    val purpleContainer: Color,
    val onPurpleContainer: Color,
    val isDark: Boolean
)

val LocalSemanticColors = staticCompositionLocalOf {
    SemanticColors(
        danger = StatusDanger,
        dangerContainer = StatusDangerContainer,
        onDangerContainer = StatusOnDangerContainer,
        warning = StatusWarning,
        warningContainer = StatusWarningContainer,
        onWarningContainer = StatusOnWarningContainer,
        success = StatusSuccess,
        successContainer = StatusSuccessContainer,
        onSuccessContainer = StatusOnSuccessContainer,
        info = StatusInfo,
        infoContainer = StatusInfoContainer,
        onInfoContainer = StatusOnInfoContainer,
        purple = StatusPurple,
        purpleContainer = StatusPurpleContainer,
        onPurpleContainer = StatusOnPurpleContainer,
        isDark = false
    )
}

val MediCareShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MediCareProTheme(
    themeMode: String = "SYSTEM",
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        "DARK" -> true
        "LIGHT" -> false
        else -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) MediCareDarkColorScheme else MediCareLightColorScheme
    val semanticColors = if (darkTheme) {
        SemanticColors(
            danger = Color(0xFFF87171),
            dangerContainer = DarkDangerContainer,
            onDangerContainer = DarkOnDangerContainer,
            warning = Color(0xFFFBBF24),
            warningContainer = DarkWarningContainer,
            onWarningContainer = DarkOnWarningContainer,
            success = Color(0xFF34D399),
            successContainer = DarkSuccessContainer,
            onSuccessContainer = DarkOnSuccessContainer,
            info = Color(0xFF60A5FA),
            infoContainer = DarkInfoContainer,
            onInfoContainer = DarkOnInfoContainer,
            purple = Color(0xFFA78BFA),
            purpleContainer = DarkPurpleContainer,
            onPurpleContainer = DarkOnPurpleContainer,
            isDark = true
        )
    } else {
        SemanticColors(
            danger = StatusDanger,
            dangerContainer = StatusDangerContainer,
            onDangerContainer = StatusOnDangerContainer,
            warning = StatusWarning,
            warningContainer = StatusWarningContainer,
            onWarningContainer = StatusOnWarningContainer,
            success = StatusSuccess,
            successContainer = StatusSuccessContainer,
            onSuccessContainer = StatusOnSuccessContainer,
            info = StatusInfo,
            infoContainer = StatusInfoContainer,
            onInfoContainer = StatusOnInfoContainer,
            purple = StatusPurple,
            purpleContainer = StatusPurpleContainer,
            onPurpleContainer = StatusOnPurpleContainer,
            isDark = false
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            runCatching {
                var ctx = view.context
                while (ctx is ContextWrapper && ctx !is Activity) {
                    ctx = ctx.baseContext
                }
                val window = (ctx as? Activity)?.window ?: return@runCatching
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MediCareTypography,
            shapes = MediCareShapes,
            content = content
        )
    }
}
