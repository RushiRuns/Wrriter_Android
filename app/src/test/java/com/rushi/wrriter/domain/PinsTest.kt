package com.rushi.wrriter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinsTest {
    // Exactly what the desktop's JSON.stringify(pins, null, 2) writes.
    private val desktop = "{\n  \"version\": 1,\n  \"pins\": [\n    \"Journal/Today.md\",\n    \"Ideas.md\"\n  ]\n}"

    @Test
    fun readsAndWritesTheDesktopsFile() {
        val pins = listOf("Journal/Today.md", "Ideas.md")

        assertEquals(pins, Pins.parse(desktop))
        assertEquals(desktop, Pins.content(pins))
        assertEquals("{\n  \"version\": 1,\n  \"pins\": []\n}", Pins.content(emptyList()))
        assertEquals(emptyList<String>(), Pins.parse(Pins.content(emptyList())))
    }

    @Test
    fun keepsNamesWithAwkwardCharacters() {
        val pins = listOf("Say \"hi\".md", "[draft] ideas, v2.md", "a\\b\ttab.md", "café.md")

        assertEquals(pins, Pins.parse(Pins.content(pins)))
        assertEquals(listOf("café.md"), Pins.parse("""{"pins":["café.md"],"version":1}"""))
    }

    @Test
    fun aDamagedFileIsNotTakenForAnEmptyOne() {
        assertNull(Pins.parse(""))
        assertNull(Pins.parse("{\"version\": 1}"))
        assertNull(Pins.parse("{\"pins\": [\"Ideas.md\""))
        assertNull(Pins.parse(desktop.dropLast(12)))
    }

    @Test
    fun pinsAndUnpinsOnce() {
        assertEquals(listOf("a.md", "b.md"), Pins.with(listOf("a.md"), "b.md", pinned = true))
        assertEquals(listOf("a.md"), Pins.with(listOf("a.md"), "a.md", pinned = true))
        assertEquals(listOf("b.md"), Pins.with(listOf("a.md", "b.md"), "a.md", pinned = false))
    }

    @Test
    fun aPinGoesWithItsNote() {
        val pins = listOf("a.md", "Work/b.md")

        assertEquals(listOf("a.md", "c.md"), Pins.moved(pins, "work/B.md", "c.md"))
        assertEquals(listOf("A.md", "Work/b.md"), Pins.moved(pins, "a.md", "A.md"))
        assertEquals(listOf("Work/b.md"), Pins.moved(pins, "a.md", null))
        // An old entry at the destination does not pass to the note arriving there.
        assertEquals(listOf("a.md"), Pins.moved(pins, "other.md", "Work/b.md"))
    }

    @Test
    fun findsThePathBelowTheVault() {
        assertEquals("Work/b.md", Pins.pathIn("primary:Documents/Vault", "primary:Documents/Vault/Work/b.md"))
        assertEquals("b.md", Pins.pathIn("primary:", "primary:b.md"))
        assertNull(Pins.pathIn("primary:Documents/Vault", "primary:Documents/Vault2/b.md"))
        assertNull(Pins.pathIn("primary:Documents/Vault", "primary:Documents/Vault"))
    }
}
