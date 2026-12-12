package com.rushi.wrriter.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class NoteListTextTest {
    private val now = Instant.parse("2026-12-12T10:00:00Z")

    private fun date(at: String) = NoteListText.date(Instant.parse(at), now, ZoneOffset.UTC)

    @Test
    fun skipsTheTitleHeading() {
        assertEquals("Short week.", NoteListText.preview("# Weekly plan\n\nShort week.", "Weekly plan"))
    }

    @Test
    fun keepsAFirstHeadingThatIsNotTheTitle() {
        assertEquals("Shopping", NoteListText.preview("# Shopping\nMilk", "note 1"))
    }

    @Test
    fun skipsTheHeadingOfANumberedCopy() {
        assertEquals("Milk", NoteListText.preview("# Untitled\nMilk", "Untitled (2)"))
    }

    @Test
    fun keepsALaterHeadingAsText() {
        assertEquals("This week", NoteListText.preview("# Plan\n## This week", "Plan"))
    }

    @Test
    fun removesMarkdownSigns() {
        assertEquals("Call Asha about the plan", NoteListText.preview("- [ ] Call **Asha** about [[Trip|the plan]]", "note 1"))
    }

    @Test
    fun removesItalicAndLinkSigns() {
        assertEquals("keep it honest, see docs", NoteListText.preview("keep it *honest*, see [docs](https://a.com)", "note 1"))
    }

    @Test
    fun skipsTheFenceOfACodeBlock() {
        assertEquals("val x = 1", NoteListText.preview("```kotlin\nval x = 1\n```", "note 1"))
    }

    @Test
    fun emptyWhenThereIsOnlyATitle() {
        assertEquals("", NoteListText.preview("# Untitled\n\n", "Untitled"))
    }

    @Test
    fun writesTheEditorDateInFull() {
        assertEquals("17 October 2026 at 08:12", NoteListText.editorDate(Instant.parse("2026-10-17T08:12:00Z"), ZoneOffset.UTC))
    }

    @Test
    fun formatsDatesByAge() {
        assertEquals("08:12", date("2026-12-12T08:12:00Z"))
        assertEquals("Yesterday", date("2026-12-11T23:59:00Z"))
        assertEquals("9 Oct", date("2026-10-09T12:00:00Z"))
        assertEquals("9 Oct 2025", date("2025-10-09T12:00:00Z"))
        assertEquals("", date("1970-01-01T00:00:00Z"))
    }
}
