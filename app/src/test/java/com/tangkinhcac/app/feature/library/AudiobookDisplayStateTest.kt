package com.tangkinhcac.app.feature.library

import org.junit.Assert.assertEquals
import org.junit.Test

class AudiobookDisplayStateTest {
    @Test
    fun `theme and driving mode keep their independent state`() {
        val darkDriving = AudiobookDisplayState().toggleTheme().enterDriving()
        assertEquals(AudiobookDisplayState(isDark = true, isDriving = true), darkDriving)
        assertEquals(AudiobookDisplayState(isDark = true), darkDriving.exitDriving())
        assertEquals(AudiobookDisplayState(), darkDriving.exitDriving().toggleTheme())
    }
}
