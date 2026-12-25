package com.aether.files.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.aether.files.model.FileCategory

enum class ThemeMode(val labelZh: String) {
    SYSTEM("跟隨系統"),
    DARK("深色模式"),
    LIGHT("淺色模式")
}

@Immutable
data class AetherExtendedColors(
    val isDark: Boolean,
    val cardBorder: Color,
    val cyanSoftBg: Color,
    val dangerSoftBg: Color,
    val warningColor: Color,
    val warningSoftBg: Color,
    val folderTint: Color,
    val accentGradient: Brush,
    val images: Color,
    val videos: Color,
    val audio: Color,
    val documents: Color,
    val apk: Color,
    val archives: Color,
    val other: Color,
    val chartTrack: Color
) {
    fun colorFor(category: FileCategory): Color = when (category) {
        FileCategory.IMAGES -> images
        FileCategory.VIDEOS -> videos
        FileCategory.AUDIO -> audio
        FileCategory.DOCUMENTS -> documents
        FileCategory.APK -> apk
        FileCategory.ARCHIVES -> archives
        FileCategory.OTHER -> other
    }
}

private val DarkExtendedColors = AetherExtendedColors(
    isDark = true,
    cardBorder = Color(0xFF233554),
    cyanSoftBg = Color(0xFF0E334D),
    dangerSoftBg = Color(0xFF3A1A22),
    warningColor = Color(0xFFFBBF24),
    warningSoftBg = Color(0xFF352811),
    folderTint = Color(0xFF38BDF8),
    accentGradient = Brush.linearGradient(
        listOf(Color(0xFF0EA5E9), Color(0xFF22D3EE))
    ),
    images = CatImagesDark,
    videos = CatVideosDark,
    audio = CatAudioDark,
    documents = CatDocumentsDark,
    apk = CatApkDark,
    archives = CatArchivesDark,
    other = CatOtherDark,
    chartTrack = Color(0xFF1E2D4D)
)

private val LightExtendedColors = AetherExtendedColors(
    isDark = false,
    cardBorder = Color(0xFFD1DFEE),
    cyanSoftBg = Color(0xFFE0F2FE),
    dangerSoftBg = Color(0xFFFEE2E2),
    warningColor = Color(0xFFD97706),
    warningSoftBg = Color(0xFFFEF3C7),
    folderTint = Color(0xFF0284C7),
    accentGradient = Brush.linearGradient(
        listOf(Color(0xFF0284C7), Color(0xFF0891B2))
    ),
    images = CatImagesLight,
    videos = CatVideosLight,
    audio = CatAudioLight,
    documents = CatDocumentsLight,
    apk = CatApkLight,
    archives = CatArchivesLight,
    other = CatOtherLight,
    chartTrack = Color(0xFFDCE8F5)
)

private val DarkColorScheme = darkColorScheme(
    primary = AetherDarkPrimary,
    onPrimary = Color(0xFF042230),
    primaryContainer = Color(0xFF0B3B54),
    onPrimaryContainer = Color(0xFFCFFAFE),
    secondary = AetherDarkSecondary,
    onSecondary = Color(0xFF042235),
    secondaryContainer = Color(0xFF143554),
    onSecondaryContainer = Color(0xFFE0F2FE),
    tertiary = AetherDarkTertiary,
    onTertiary = Color(0xFF1E1B4B),
    tertiaryContainer = Color(0xFF282A5A),
    onTertiaryContainer = Color(0xFFE0E7FF),
    background = AetherDarkCanvas,
    onBackground = AetherDarkOnSurface,
    surface = AetherDarkSurface,
    onSurface = AetherDarkOnSurface,
    surfaceVariant = AetherDarkSurfaceContainer,
    onSurfaceVariant = AetherDarkOnSurfaceVariant,
    surfaceContainerLowest = AetherDarkCanvas,
    surfaceContainerLow = AetherDarkSurface,
    surfaceContainer = AetherDarkSurfaceContainer,
    surfaceContainerHigh = AetherDarkSurfaceContainerHigh,
    surfaceContainerHighest = Color(0xFF26385E),
    outline = AetherDarkOutline,
    outlineVariant = Color(0xFF1C2C49),
    error = AetherDarkError,
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF4C1720),
    onErrorContainer = Color(0xFFFEE2E2)
)

private val LightColorScheme = lightColorScheme(
    primary = AetherLightPrimary,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = AetherLightSecondary,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF155E75),
    tertiary = AetherLightTertiary,
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE0E7FF),
    onTertiaryContainer = Color(0xFF312E81),
    background = AetherLightCanvas,
    onBackground = AetherLightOnSurface,
    surface = AetherLightSurface,
    onSurface = AetherLightOnSurface,
    surfaceVariant = AetherLightSurfaceContainer,
    onSurfaceVariant = AetherLightOnSurfaceVariant,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFE),
    surfaceContainer = AetherLightSurfaceContainer,
    surfaceContainerHigh = AetherLightSurfaceContainerHigh,
    surfaceContainerHighest = Color(0xFFCFDFF0),
    outline = AetherLightOutline,
    outlineVariant = Color(0xFFE2ECF6),
    error = AetherLightError,
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

val LocalAetherColors = staticCompositionLocalOf { DarkExtendedColors }

object AetherTheme {
    val colors: AetherExtendedColors
        @Composable
        get() = LocalAetherColors.current
}

@Composable
fun AetherFilesTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val colorScheme = if (isDark) DarkColorScheme else LightColorScheme
    val extendedColors = if (isDark) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalAetherColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AetherTypography,
            content = content
        )
    }
}
