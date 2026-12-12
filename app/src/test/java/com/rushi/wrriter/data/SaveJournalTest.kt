package com.rushi.wrriter.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SaveJournalTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun bytes(text: String) = text.toByteArray(Charsets.UTF_8)

    private fun save(intended: String, previous: String = "old", noteId: String = "content://a/Note.md") =
        PendingSave(noteId, bytes(intended), bytes(previous))

    private fun recovery(onDisk: String?) = recoveryFor(onDisk?.let(::bytes), save("old and new"))

    @Test
    fun anEntryCanBeReadBackByALaterRun() {
        assertTrue(SaveJournal(folder.root).put(save("new text")))

        val read = SaveJournal(folder.root).all().single()

        assertEquals("content://a/Note.md", read.noteId)
        assertArrayEquals(bytes("new text"), read.intended)
        assertArrayEquals(bytes("old"), read.previous)
    }

    @Test
    fun aLaterSaveOfTheSameNoteReplacesTheEntry() {
        val journal = SaveJournal(folder.root)
        journal.put(save("first"))
        journal.put(save("second"))

        assertArrayEquals(bytes("second"), journal.all().single().intended)
    }

    @Test
    fun aCrossedOffEntryIsGone() {
        val journal = SaveJournal(folder.root)
        journal.put(save("first"))
        journal.put(save("other", noteId = "content://a/Other.md"))
        journal.remove("content://a/Note.md")

        assertNull(journal.get("content://a/Note.md"))
        assertEquals(listOf("content://a/Other.md"), journal.all().map { it.noteId })
    }

    @Test
    fun aWholeFileNeedsNothing() {
        assertEquals(Recovery.ALREADY_SAVED, recovery("old and new"))
    }

    @Test
    fun aCutShortOrEmptyFileIsWrittenAgain() {
        assertEquals(Recovery.FINISH_WRITE, recovery("old an"))
        assertEquals(Recovery.FINISH_WRITE, recovery(""))
    }

    @Test
    fun aFileTheWriteNeverReachedIsWritten() {
        assertEquals(Recovery.FINISH_WRITE, recovery("old"))
    }

    @Test
    fun aMissingOrDifferentFileIsLeftAlone() {
        assertEquals(Recovery.KEEP_COPY, recovery(null))
        assertEquals(Recovery.KEEP_COPY, recovery("from the PC"))
    }
}
