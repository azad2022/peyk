package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

enum class ChatVisualStyle {
    TELEGRAM,
    WHATSAPP
}

enum class AppDarkMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Immutable
data class ChatPalette(
    val topBarContainer: Color,
    val topBarContent: Color,
    val outgoingBubble: Color,
    val incomingBubble: Color,
    val outgoingText: Color,
    val incomingText: Color,
    val outgoingMeta: Color,
    val incomingMeta: Color,
    val inputBarContainer: Color,
    val wallpaperOverlay: Color,
    val accent: Color,
    val fabContainer: Color,
    val fabContent: Color,
    val datePillContainer: Color,
    val datePillContent: Color,
    val isDark: Boolean,
    val onAccent: Color = Color.White
)

val LocalChatPalette = staticCompositionLocalOf {
    ChatPalette(
        topBarContainer = TgBluePrimary,
        topBarContent = Color.White,
        outgoingBubble = TgOutgoingBubbleLight,
        incomingBubble = TgIncomingBubbleLight,
        outgoingText = Color(0xFF14181C),
        incomingText = Color(0xFF14181C),
        outgoingMeta = TgOutgoingMetaLight,
        incomingMeta = TgIncomingMetaLight,
        inputBarContainer = Color.White,
        wallpaperOverlay = Color(0x18517DA2),
        accent = TgAccentSky,
        fabContainer = TgAccentSky,
        fabContent = Color.White,
        datePillContainer = Color(0x664A6572),
        datePillContent = Color.White,
        isDark = false,
        onAccent = Color.White
    )
}

val LocalSoundEffectsEnabled = staticCompositionLocalOf { true }
val LocalPeykSoundEngine = staticCompositionLocalOf<com.example.media.PeykSoundEngine?> { null }

@Composable
fun PeykTheme(
    visualStyle: ChatVisualStyle = ChatVisualStyle.TELEGRAM,
    darkMode: AppDarkMode = AppDarkMode.SYSTEM,
    fontScale: Float = 0.85f,
    content: @Composable () -> Unit
) {
    val isDark = when (darkMode) {
        AppDarkMode.SYSTEM -> isSystemInDarkTheme()
        AppDarkMode.LIGHT -> false
        AppDarkMode.DARK -> true
    }

    val chatPalette = remember(visualStyle, isDark) {
        when {
            visualStyle == ChatVisualStyle.TELEGRAM && !isDark -> ChatPalette(
                topBarContainer = TgBluePrimary,
                topBarContent = Color.White,
                outgoingBubble = TgOutgoingBubbleLight,
                incomingBubble = TgIncomingBubbleLight,
                outgoingText = Color(0xFF14181C),
                incomingText = Color(0xFF14181C),
                outgoingMeta = TgOutgoingMetaLight,
                incomingMeta = TgIncomingMetaLight,
                inputBarContainer = Color.White,
                wallpaperOverlay = Color(0x14517DA2),
                accent = TgAccentSky,
                fabContainer = TgAccentSky,
                fabContent = Color.White,
                datePillContainer = Color(0xB83C5568),
                datePillContent = Color.White,
                isDark = false,
                onAccent = Color.White
            )
            visualStyle == ChatVisualStyle.TELEGRAM && isDark -> ChatPalette(
                topBarContainer = TgNightHeader,
                topBarContent = Color(0xFFF1F5F9),
                outgoingBubble = TgNightOutgoingBubble,
                incomingBubble = TgNightIncomingBubble,
                outgoingText = Color(0xFFF1F5F9),
                incomingText = Color(0xFFF1F5F9),
                outgoingMeta = Color(0xFFA9D0F5),
                incomingMeta = TgNightMeta,
                inputBarContainer = TgNightHeader,
                wallpaperOverlay = Color(0xDF0F1821),
                accent = TgNightAccent,
                fabContainer = TgNightAccent,
                fabContent = Color(0xFF061D30),
                datePillContainer = Color(0xD9243445),
                datePillContent = Color(0xFFE6EEF6),
                isDark = true,
                onAccent = Color(0xFF061D30)
            )
            visualStyle == ChatVisualStyle.WHATSAPP && !isDark -> ChatPalette(
                topBarContainer = WaTealPrimary,
                topBarContent = Color.White,
                outgoingBubble = WaOutgoingBubbleLight,
                incomingBubble = WaIncomingBubbleLight,
                outgoingText = Color(0xFF111B21),
                incomingText = Color(0xFF111B21),
                outgoingMeta = Color(0xFF3A6943),
                incomingMeta = Color(0xFF54656F),
                inputBarContainer = Color(0xFFF0F2F5),
                wallpaperOverlay = Color(0x2AEFEAE2),
                accent = WaTealAccentLight,
                fabContainer = WaTealAccentLight,
                fabContent = Color.White,
                datePillContainer = Color(0xE6FFFFFF),
                datePillContent = Color(0xFF3B4A54),
                isDark = false,
                onAccent = Color.White
            )
            else -> ChatPalette(
                topBarContainer = WaDarkHeader,
                topBarContent = Color(0xFFE9EDEF),
                outgoingBubble = WaDarkOutgoingBubble,
                incomingBubble = WaDarkIncomingBubble,
                outgoingText = Color(0xFFE9EDEF),
                incomingText = Color(0xFFE9EDEF),
                outgoingMeta = Color(0xFFA6DCD0),
                incomingMeta = Color(0xFF9FB0BA),
                inputBarContainer = WaDarkHeader,
                wallpaperOverlay = Color(0xE60B141A),
                accent = WaGreenAccent,
                fabContainer = WaGreenAccent,
                fabContent = Color(0xFF042914),
                datePillContainer = Color(0xE01F2C34),
                datePillContent = Color(0xFFD6E0E5),
                isDark = true,
                onAccent = Color(0xFF042914)
            )
        }
    }

    val colorScheme = remember(visualStyle, isDark, chatPalette) {
        if (isDark) {
            if (visualStyle == ChatVisualStyle.TELEGRAM) {
                darkColorScheme(
                    primary = chatPalette.accent,
                    onPrimary = chatPalette.onAccent,
                    primaryContainer = Color(0xFF1E3A54),
                    onPrimaryContainer = Color(0xFFDCEEFF),
                    secondary = chatPalette.accent,
                    onSecondary = chatPalette.onAccent,
                    secondaryContainer = Color(0xFF243B53),
                    onSecondaryContainer = Color(0xFFE0F0FF),
                    tertiary = Color(0xFF7DD3FC),
                    onTertiary = Color(0xFF082032),
                    tertiaryContainer = Color(0xFF1B3A4B),
                    onTertiaryContainer = Color(0xFFE0F2FE),
                    background = TgNightBackground,
                    onBackground = Color(0xFFF1F5F9),
                    surface = TgNightSurface,
                    onSurface = Color(0xFFF1F5F9),
                    surfaceVariant = Color(0xFF253445),
                    onSurfaceVariant = Color(0xFFB3C1CF),
                    surfaceContainerLowest = Color(0xFF10171E),
                    surfaceContainerLow = Color(0xFF18222C),
                    surfaceContainer = Color(0xFF1D2733),
                    surfaceContainerHigh = Color(0xFF243241),
                    surfaceContainerHighest = Color(0xFF2C3B4D),
                    surfaceTint = Color.Transparent,
                    outline = Color(0xFF607488),
                    outlineVariant = Color(0xFF344454),
                    error = Color(0xFFFF6B6B),
                    onError = Color(0xFF3B0808),
                    errorContainer = Color(0xFF5C1A1A),
                    onErrorContainer = Color(0xFFFFDAD6)
                )
            } else {
                darkColorScheme(
                    primary = chatPalette.accent,
                    onPrimary = chatPalette.onAccent,
                    primaryContainer = Color(0xFF124030),
                    onPrimaryContainer = Color(0xFFCFFFE1),
                    secondary = chatPalette.accent,
                    onSecondary = chatPalette.onAccent,
                    secondaryContainer = Color(0xFF174435),
                    onSecondaryContainer = Color(0xFFD5FFE4),
                    tertiary = Color(0xFF4ADE80),
                    onTertiary = Color(0xFF042914),
                    tertiaryContainer = Color(0xFF143D2B),
                    onTertiaryContainer = Color(0xFFDCFCE7),
                    background = WaDarkBackground,
                    onBackground = Color(0xFFE9EDEF),
                    surface = WaDarkHeader,
                    onSurface = Color(0xFFE9EDEF),
                    surfaceVariant = Color(0xFF27363F),
                    onSurfaceVariant = Color(0xFFAAB8C2),
                    surfaceContainerLowest = Color(0xFF080F14),
                    surfaceContainerLow = Color(0xFF121C22),
                    surfaceContainer = Color(0xFF1B262D),
                    surfaceContainerHigh = Color(0xFF223039),
                    surfaceContainerHighest = Color(0xFF2A3A44),
                    surfaceTint = Color.Transparent,
                    outline = Color(0xFF5C717D),
                    outlineVariant = Color(0xFF33444E),
                    error = Color(0xFFFF6B6B),
                    onError = Color(0xFF3B0808),
                    errorContainer = Color(0xFF5C1A1A),
                    onErrorContainer = Color(0xFFFFDAD6)
                )
            }
        } else {
            if (visualStyle == ChatVisualStyle.TELEGRAM) {
                lightColorScheme(
                    primary = chatPalette.accent,
                    onPrimary = Color.White,
                    primaryContainer = Color(0xFFD7EEFC),
                    onPrimaryContainer = Color(0xFF09324F),
                    secondary = chatPalette.topBarContainer,
                    onSecondary = Color.White,
                    secondaryContainer = Color(0xFFE1EFFA),
                    onSecondaryContainer = Color(0xFF0E3554),
                    tertiary = Color(0xFF0284C7),
                    onTertiary = Color.White,
                    background = TgBackgroundLight,
                    onBackground = Color(0xFF111827),
                    surface = Color.White,
                    onSurface = Color(0xFF111827),
                    surfaceVariant = TgSurfaceVariantLight,
                    onSurfaceVariant = Color(0xFF526071),
                    surfaceContainerLowest = Color.White,
                    surfaceContainerLow = Color(0xFFF8FAFC),
                    surfaceContainer = Color(0xFFF3F6F9),
                    surfaceContainerHigh = Color(0xFFEDF1F5),
                    surfaceContainerHighest = Color(0xFFE5EBF0),
                    surfaceTint = Color.Transparent,
                    outline = Color(0xFF7B8794),
                    outlineVariant = Color(0xFFD8E0E8),
                    error = Color(0xFFD32F2F),
                    onError = Color.White,
                    errorContainer = Color(0xFFFFDAD6),
                    onErrorContainer = Color(0xFF410002)
                )
            } else {
                lightColorScheme(
                    primary = chatPalette.accent,
                    onPrimary = Color.White,
                    primaryContainer = Color(0xFFD0F5EA),
                    onPrimaryContainer = Color(0xFF04382C),
                    secondary = chatPalette.topBarContainer,
                    onSecondary = Color.White,
                    secondaryContainer = Color(0xFFD7F2EA),
                    onSecondaryContainer = Color(0xFF063B30),
                    tertiary = Color(0xFF0F766E),
                    onTertiary = Color.White,
                    background = Color.White,
                    onBackground = Color(0xFF111B21),
                    surface = Color.White,
                    onSurface = Color(0xFF111B21),
                    surfaceVariant = Color(0xFFF0F2F5),
                    onSurfaceVariant = Color(0xFF54656F),
                    surfaceContainerLowest = Color.White,
                    surfaceContainerLow = Color(0xFFF8FAF9),
                    surfaceContainer = Color(0xFFF2F5F4),
                    surfaceContainerHigh = Color(0xFFEBF0EE),
                    surfaceContainerHighest = Color(0xFFE2E8E5),
                    surfaceTint = Color.Transparent,
                    outline = Color(0xFF73848D),
                    outlineVariant = Color(0xFFD5DEE2),
                    error = Color(0xFFD32F2F),
                    onError = Color.White,
                    errorContainer = Color(0xFFFFDAD6),
                    onErrorContainer = Color(0xFF410002)
                )
            }
        }
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, fontScale) {
        Density(
            density = baseDensity.density,
            fontScale = (baseDensity.fontScale * fontScale).coerceIn(0.75f, 1.75f)
        )
    }

    CompositionLocalProvider(
        LocalChatPalette provides chatPalette,
        LocalDensity provides scaledDensity
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
