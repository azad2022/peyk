package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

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
    val isDark: Boolean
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
        isDark = false
    )
}

@Composable
fun PeykTheme(
    visualStyle: ChatVisualStyle = ChatVisualStyle.TELEGRAM,
    darkMode: AppDarkMode = AppDarkMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (darkMode) {
        AppDarkMode.SYSTEM -> isSystemInDarkTheme()
        AppDarkMode.LIGHT -> false
        AppDarkMode.DARK -> true
    }

    val chatPalette = when {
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
            datePillContainer = Color(0x70435E73),
            datePillContent = Color.White,
            isDark = false
        )
        visualStyle == ChatVisualStyle.TELEGRAM && isDark -> ChatPalette(
            topBarContainer = TgNightHeader,
            topBarContent = Color.White,
            outgoingBubble = TgNightOutgoingBubble,
            incomingBubble = TgNightIncomingBubble,
            outgoingText = Color(0xFFF0F4F8),
            incomingText = Color(0xFFF0F4F8),
            outgoingMeta = Color(0xFF9AC5EB),
            incomingMeta = TgNightMeta,
            inputBarContainer = TgNightHeader,
            wallpaperOverlay = Color(0xDF0F1821),
            accent = TgNightAccent,
            fabContainer = TgNightAccent,
            fabContent = Color.White,
            datePillContainer = Color(0x991F2C38),
            datePillContent = Color(0xFFE0E8F0),
            isDark = true
        )
        visualStyle == ChatVisualStyle.WHATSAPP && !isDark -> ChatPalette(
            topBarContainer = WaTealPrimary,
            topBarContent = Color.White,
            outgoingBubble = WaOutgoingBubbleLight,
            incomingBubble = WaIncomingBubbleLight,
            outgoingText = Color(0xFF111B21),
            incomingText = Color(0xFF111B21),
            outgoingMeta = Color(0xFF4E7A56),
            incomingMeta = Color(0xFF667781),
            inputBarContainer = Color(0xFFF0F2F5),
            wallpaperOverlay = Color(0x2AEFEAE2),
            accent = WaGreenAccent,
            fabContainer = WaGreenAccent,
            fabContent = Color.White,
            datePillContainer = Color(0xE6FFFFFF),
            datePillContent = Color(0xFF54656F),
            isDark = false
        )
        else -> ChatPalette(
            topBarContainer = WaDarkHeader,
            topBarContent = Color(0xFFE9EDEF),
            outgoingBubble = WaDarkOutgoingBubble,
            incomingBubble = WaDarkIncomingBubble,
            outgoingText = Color(0xFFE9EDEF),
            incomingText = Color(0xFFE9EDEF),
            outgoingMeta = Color(0xFF96C4BA),
            incomingMeta = Color(0xFF8696A0),
            inputBarContainer = WaDarkHeader,
            wallpaperOverlay = Color(0xE60B141A),
            accent = WaGreenAccent,
            fabContainer = WaGreenAccent,
            fabContent = Color(0xFF0B141A),
            datePillContainer = Color(0xD9182229),
            datePillContent = Color(0xFF8696A0),
            isDark = true
        )
    }

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = chatPalette.accent,
            onPrimary = Color.White,
            secondary = chatPalette.topBarContainer,
            background = if (visualStyle == ChatVisualStyle.TELEGRAM) TgNightBackground else WaDarkBackground,
            surface = if (visualStyle == ChatVisualStyle.TELEGRAM) TgNightSurface else WaDarkHeader,
            surfaceVariant = if (visualStyle == ChatVisualStyle.TELEGRAM) Color(0xFF233040) else Color(0xFF2A3942),
            onBackground = Color(0xFFF0F4F8),
            onSurface = Color(0xFFF0F4F8),
            onSurfaceVariant = Color(0xFF9AA8B6)
        )
    } else {
        lightColorScheme(
            primary = chatPalette.topBarContainer,
            onPrimary = Color.White,
            secondary = chatPalette.accent,
            background = TgBackgroundLight,
            surface = Color.White,
            surfaceVariant = TgSurfaceVariantLight,
            onBackground = Color(0xFF14181C),
            onSurface = Color(0xFF14181C),
            onSurfaceVariant = Color(0xFF6B7785)
        )
    }

    CompositionLocalProvider(LocalChatPalette provides chatPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
