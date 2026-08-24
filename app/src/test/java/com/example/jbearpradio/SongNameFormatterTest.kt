package com.example.jbearpradio

import org.junit.Assert.assertEquals
import org.junit.Test

class SongNameFormatterTest {

    @Test
    fun `removes mp3 suffix`() {
        assertEquals("Song Title", SongNameFormatter.clean("Song Title.mp3"))
    }

    @Test
    fun `replaces underscores with spaces`() {
        assertEquals("Some Song Name", SongNameFormatter.clean("Some_Song_Name.mp3"))
    }

    @Test
    fun `spaces out hyphens between artist and title`() {
        assertEquals("Artist - Title", SongNameFormatter.clean("Artist-Title.mp3"))
    }

    @Test
    fun `trims surrounding whitespace`() {
        assertEquals("Song", SongNameFormatter.clean(" Song .mp3"))
    }

    @Test
    fun `handles empty input`() {
        assertEquals("", SongNameFormatter.clean(""))
    }

    @Test
    fun `real world header example`() {
        assertEquals(
            "Wiz Khalifa  Empire of the Sun  -  The Thrill",
            SongNameFormatter.clean("Wiz Khalifa_ Empire of the Sun - The Thrill.mp3")
        )
    }
}
