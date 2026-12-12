package com.rushi.wrriter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteSearchTest {

    private fun words(query: String) = NoteSearch.words(query)

    @Test
    fun `words are split on spaces and repeats dropped`() {
        assertEquals(listOf("trip", "plan"), words("  trip   plan trip "))
        assertEquals(emptyList<String>(), words("   "))
    }

    @Test
    fun `a note matches when every word is in its text, in any order, ignoring case`() {
        val match = NoteSearch.match("Ideas", "Plan the TRIP to Goa", words("trip plan"))
        assertNotNull(match)
        assertFalse(match!!.inTitle)
    }

    @Test
    fun `a note missing one of the words does not match`() {
        assertNull(NoteSearch.match("Ideas", "Plan the trip", words("trip budget")))
        assertNull(NoteSearch.match("Ideas", "anything", emptyList()))
    }

    @Test
    fun `words can be split between the name and the text`() {
        val match = NoteSearch.match("Goa trip", "book flights", words("goa flights"))
        assertNotNull(match)
        assertFalse(match!!.inTitle)
    }

    @Test
    fun `a name with every word counts as a title match`() {
        assertTrue(NoteSearch.match("Goa trip", "", words("trip goa"))!!.inTitle)
    }

    @Test
    fun `the snippet is the text around the first match, on one line`() {
        val content = "a".repeat(100) + " needle\n\nin   a haystack " + "b".repeat(100)
        val snippet = NoteSearch.match("x", content, words("needle"))!!.snippet

        assertTrue(snippet.startsWith("…"))
        assertTrue(snippet.endsWith("…"))
        assertTrue(snippet.contains("needle in a haystack"))
        assertFalse(snippet.contains("\n"))
    }

    @Test
    fun `a match at the very start has no leading dots`() {
        assertEquals("needle here", NoteSearch.match("x", "needle here", words("needle"))!!.snippet)
    }

    @Test
    fun `when only the name matches the snippet is the note's first line`() {
        val snippet = NoteSearch.match("Goa", "\n# Heading line\nmore", words("goa"))!!.snippet
        assertEquals("Heading line", snippet)
    }

    @Test
    fun `highlight ranges cover every occurrence of every word`() {
        val ranges = NoteSearch.ranges("Trip to the trip, plan", words("trip plan"))
        assertEquals(listOf(0..3, 12..15, 18..21).toSet(), ranges.toSet())
    }

    @Test
    fun `other languages match too`() {
        assertNotNull(NoteSearch.match("दिन", "आज का दिन अच्छा था", words("दिन")))
        assertNotNull(NoteSearch.match("Café", "", words("café")))
    }
}
