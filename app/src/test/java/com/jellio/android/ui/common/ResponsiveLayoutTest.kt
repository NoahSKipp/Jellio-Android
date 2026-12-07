package com.jellio.android.ui.common

import com.jellio.android.ui.nav.shouldExpandSidebar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponsiveLayoutTest {

    @Test
    fun `windowLayoutModeFor classifies phone, foldable, and tablet sizes`() {
        assertEquals(WindowLayoutMode.COMPACT_PORTRAIT, windowLayoutModeFor(widthDp = 412, heightDp = 915))
        assertEquals(WindowLayoutMode.COMPACT_PORTRAIT, windowLayoutModeFor(widthDp = 599, heightDp = 800))
        assertEquals(WindowLayoutMode.COMPACT_LANDSCAPE, windowLayoutModeFor(widthDp = 915, heightDp = 412))
        assertEquals(WindowLayoutMode.COMPACT_LANDSCAPE, windowLayoutModeFor(widthDp = 600, heightDp = 499))
        assertEquals(WindowLayoutMode.TABLET_OR_WIDE, windowLayoutModeFor(widthDp = 600, heightDp = 500))
        assertEquals(WindowLayoutMode.TABLET_OR_WIDE, windowLayoutModeFor(widthDp = 600, heightDp = 800))
        assertEquals(WindowLayoutMode.TABLET_OR_WIDE, windowLayoutModeFor(widthDp = 800, heightDp = 1280))
        assertEquals(WindowLayoutMode.TABLET_OR_WIDE, windowLayoutModeFor(widthDp = 1280, heightDp = 800))
    }

    @Test
    fun `shouldUseBottomNav and shouldUseHeroCarousel enable mobile nav and hero on tablets`() {
        assertTrue(shouldUseBottomNav(WindowLayoutMode.COMPACT_PORTRAIT))
        assertTrue(shouldUseBottomNav(WindowLayoutMode.TABLET_OR_WIDE))
        assertFalse(shouldUseBottomNav(WindowLayoutMode.COMPACT_LANDSCAPE))

        assertTrue(shouldUseHeroCarousel(WindowLayoutMode.COMPACT_PORTRAIT))
        assertTrue(shouldUseHeroCarousel(WindowLayoutMode.TABLET_OR_WIDE))
        assertFalse(shouldUseHeroCarousel(WindowLayoutMode.COMPACT_LANDSCAPE))
    }

    @Test
    fun `heroCarouselHeightDp keeps phone height fixed and clamps tablet height`() {
        assertEquals(430f, heroCarouselHeightDp(WindowLayoutMode.COMPACT_PORTRAIT, viewportHeightDp = 915f), 0.01f)
        assertEquals(430f, heroCarouselHeightDp(WindowLayoutMode.COMPACT_LANDSCAPE, viewportHeightDp = 412f), 0.01f)
        assertEquals(380f, heroCarouselHeightDp(WindowLayoutMode.TABLET_OR_WIDE, viewportHeightDp = 600f), 0.01f)
        assertEquals(432f, heroCarouselHeightDp(WindowLayoutMode.TABLET_OR_WIDE, viewportHeightDp = 800f), 0.01f)
        assertEquals(520f, heroCarouselHeightDp(WindowLayoutMode.TABLET_OR_WIDE, viewportHeightDp = 1280f), 0.01f)
    }

    @Test
    fun `shouldExpandSidebar never expands in touch mode or when forceCollapsed`() {
        assertFalse(shouldExpandSidebar(hasFocus = true, forceCollapsed = false, isTouchMode = true))
        assertFalse(shouldExpandSidebar(hasFocus = true, forceCollapsed = true, isTouchMode = true))
        assertFalse(shouldExpandSidebar(hasFocus = true, forceCollapsed = true, isTouchMode = false))
        assertFalse(shouldExpandSidebar(hasFocus = false, forceCollapsed = false, isTouchMode = false))
        assertTrue(shouldExpandSidebar(hasFocus = true, forceCollapsed = false, isTouchMode = false))
    }
}
