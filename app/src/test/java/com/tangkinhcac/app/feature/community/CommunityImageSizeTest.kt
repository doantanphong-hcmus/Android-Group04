package com.tangkinhcac.app.feature.community

import org.junit.Assert.assertEquals
import org.junit.Test

class CommunityImageSizeTest {
    @Test fun `ordinary photos use their natural landscape square and portrait ratios`() {
        assertEquals(150, CommunityImageSize.height(300, 1200, 600, 420))
        assertEquals(300, CommunityImageSize.height(300, 1200, 1200, 420))
        assertEquals(400, CommunityImageSize.height(300, 600, 800, 420))
    }

    @Test fun `extreme ratios have bounded frames while fit center preserves the image`() {
        assertEquals(420, CommunityImageSize.height(300, 100, 8000, 420))
        assertEquals(100, CommunityImageSize.height(300, 8000, 100, 420))
        assertEquals(420, CommunityImageSize.height(900, 1200, 1200, 420))
    }

    @Test fun `loading placeholders and zero width have predictable sizes`() {
        assertEquals(225, CommunityImageSize.height(300, 0, 0, 420))
        assertEquals(0, CommunityImageSize.height(0, 600, 800, 420))
    }
}
