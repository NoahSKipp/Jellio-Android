package com.jellio.android.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

enum class WindowLayoutMode {
    COMPACT_PORTRAIT, // Phone portrait (width < 600dp and height >= width)
    COMPACT_LANDSCAPE, // Phone landscape (height < 500dp)
    TABLET_OR_WIDE, // Tablet / foldable / wide landscape (>= 600dp width and >= 500dp height)
}

fun windowLayoutModeFor(widthDp: Int, heightDp: Int): WindowLayoutMode = when {
    widthDp < 600 -> WindowLayoutMode.COMPACT_PORTRAIT
    heightDp < 500 -> WindowLayoutMode.COMPACT_LANDSCAPE
    else -> WindowLayoutMode.TABLET_OR_WIDE
}

fun shouldUseBottomNav(mode: WindowLayoutMode): Boolean =
    mode != WindowLayoutMode.COMPACT_LANDSCAPE

fun shouldUseHeroCarousel(mode: WindowLayoutMode): Boolean =
    mode != WindowLayoutMode.COMPACT_LANDSCAPE

fun heroCarouselHeightDp(mode: WindowLayoutMode, viewportHeightDp: Float): Float = when (mode) {
    WindowLayoutMode.TABLET_OR_WIDE -> (viewportHeightDp * 0.54f).coerceIn(380f, 520f)
    else -> 430f
}

@Composable
fun rememberWindowLayoutMode(): WindowLayoutMode {
    val config = LocalConfiguration.current
    return windowLayoutModeFor(config.screenWidthDp, config.screenHeightDp)
}

@Composable
fun isCompactScreen(): Boolean = rememberWindowLayoutMode() != WindowLayoutMode.TABLET_OR_WIDE
