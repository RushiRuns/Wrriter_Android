package com.rushi.wrriter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteNameTest {

    @Test
    fun `a normal name is kept, with spaces trimmed`() {
        assertEquals(NoteNameCheck.Ok("Trip plan"), NoteName.check("  Trip plan  "))
    }

    @Test
    fun `a typed md extension is dropped so the file isn't called x md md`() {
        assertEquals(NoteNameCheck.Ok("ideas"), NoteName.check("ideas.md"))
        assertEquals(NoteNameCheck.Ok("ideas"), NoteName.check("ideas.MD "))
    }

    @Test
    fun `names that are empty are refused`() {
        assertTrue(NoteName.check("") is NoteNameCheck.Problem)
        assertTrue(NoteName.check("   ") is NoteNameCheck.Problem)
        assertTrue(NoteName.check(".md") is NoteNameCheck.Problem)
    }

    @Test
    fun `characters Windows rejects are refused`() {
        for (bad in listOf("a/b", "a\\b", "a:b", "a*b", "a?b", "a\"b", "a<b", "a>b", "a|b", "a\nb")) {
            assertTrue(bad, NoteName.check(bad) is NoteNameCheck.Problem)
        }
    }

    @Test
    fun `dots at the start or end are refused`() {
        assertTrue(NoteName.check(".hidden") is NoteNameCheck.Problem)
        assertTrue(NoteName.check("notes.") is NoteNameCheck.Problem)
    }

    @Test
    fun `very long names are refused`() {
        assertTrue(NoteName.check("a".repeat(121)) is NoteNameCheck.Problem)
        assertEquals(NoteNameCheck.Ok("a".repeat(120)), NoteName.check("a".repeat(120)))
    }

    @Test
    fun `other languages and punctuation are fine`() {
        assertEquals(NoteNameCheck.Ok("दिन 1 - Café (draft)"), NoteName.check("दिन 1 - Café (draft)"))
    }

    @Test
    fun `a folder name keeps a trailing md but follows the other rules`() {
        assertEquals(NoteNameCheck.Ok("Archive.md"), NoteName.checkFolder("Archive.md"))
        assertEquals(NoteNameCheck.Ok("Journal"), NoteName.checkFolder("  Journal "))
        assertTrue(NoteName.checkFolder("a/b") is NoteNameCheck.Problem)
        assertTrue(NoteName.checkFolder(".hidden") is NoteNameCheck.Problem)
        assertTrue(NoteName.checkFolder("  ") is NoteNameCheck.Problem)
    }
}
