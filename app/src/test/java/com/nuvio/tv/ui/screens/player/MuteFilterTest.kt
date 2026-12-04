package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MuteFilterTest {

    private val matcher = MuteWordMatcher(listOf("god", "oh my god", "jesus", "for god's sake"))

    @Test
    fun `matches whole words regardless of case`() {
        assertEquals(1, matcher.find("Oh GOD, no").size)
        assertTrue(matcher.find("Godfrey went to the goods store").isEmpty())
    }

    @Test
    fun `prefers the longer phrase`() {
        val text = "Oh my God, look at that"
        val ranges = matcher.find(text)
        assertEquals(1, ranges.size)
        assertEquals("Oh my God", text.substring(ranges.single()))
    }

    @Test
    fun `matches phrases across punctuation and curly apostrophes`() {
        val text = MuteFilterTiming.cleanText("For god’s sake,\nJesus!")
        assertEquals(2, matcher.find(text).size)
    }

    @Test
    fun `strips formatting tags`() {
        assertEquals("Hello there you", MuteFilterTiming.cleanText("<i>Hello</i>\\N{\\an8}there\nyou"))
    }

    @Test
    fun `later words get later and wider windows`() {
        val text = "Well I really did not expect that at all, Jesus"
        val windows = MuteFilterTiming.wordWindows(text, matcher.find(text), onsetMs = 10_000L)
        val window = windows.single()
        val expectedSpoken = 10_000L + text.indexOf("Jesus") * MuteFilterTiming.MS_PER_CHAR
        assertTrue(expectedSpoken in window)
        assertTrue(window.endMs - window.startMs > MuteFilterTiming.MIN_WORD_MS + 550L)
    }

    @Test
    fun `empty list matches nothing`() {
        val empty = MuteWordMatcher(listOf("  ", ""))
        assertTrue(empty.isEmpty)
        assertTrue(empty.find("god").isEmpty())
    }

    @Test
    fun `star matches longer forms of a word only`() {
        val swear = MuteWordMatcher(listOf("curse*", "ass"))
        assertEquals(1, swear.find("He was cursed again").size)
        assertEquals(1, swear.find("Curse it").size)
        assertTrue(swear.find("I assume so, cur").isEmpty())
    }

    @Test
    fun `selection combines lists, own words and switched-off words`() {
        val presets = mapOf(
            MuteWordPresets.BLASPHEMY to listOf("god", "jesus"),
            MuteWordPresets.SWEARING to listOf("damn")
        )
        val selection = MuteWordSelection(
            presets = setOf(MuteWordPresets.BLASPHEMY),
            allowedWords = setOf("god"),
            customWords = listOf("gosh")
        )
        assertEquals(listOf("jesus", "gosh"), selection.phrases(presets))
    }
}
