package com.tangkinhcac.app.feature.library

import com.tangkinhcac.app.data.repository.AudiobookVoice
import org.junit.Assert.assertEquals
import org.junit.Test

class PickVoiceTest {
    private val northFemale = AudiobookVoice("north_female", "north", "female")
    private val northMale = AudiobookVoice("north_male", "north", "male")
    private val southMale = AudiobookVoice("south_male", "south", "male")
    private val voices = listOf(northFemale, northMale, southMale)

    @Test
    fun `region and gender change independently, falling back when the pair is missing`() {
        assertEquals(northMale, pickVoice(voices, northFemale, gender = "male"))
        assertEquals(northMale, pickVoice(voices, southMale, region = "north"))
        assertEquals(southMale, pickVoice(voices, northFemale, region = "south"))
        assertEquals(null, pickVoice(voices, northFemale, region = "central"))
    }
}
