package com.rushi.wrriter.quicknote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class QuickNoteOutboxTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun outbox() = QuickNoteOutbox(folder.root.resolve("pending"))

    @Test
    fun aCaptureIsKeptUntilRemoved() {
        val added = outbox().add("Title", "first\n\nsecond\n", "vault", "Watch later")!!
        assertEquals(listOf(added), outbox().all())
        assertEquals("first\n\nsecond\n", outbox().all().single().body)

        outbox().remove(added.id)
        assertTrue(outbox().all().isEmpty())
    }

    @Test
    fun anEmptyTitleStaysEmpty() {
        outbox().add("", "only a note", "vault", "")
        val kept = outbox().all().single()
        assertEquals("", kept.title)
        assertEquals("only a note", kept.body)
        assertEquals("", kept.folder)
    }

    @Test
    fun aTitleStaysOnOneLine() {
        outbox().add("two\nlines", "", "vault", "Inbox")
        assertEquals("two lines", outbox().all().single().title)
    }

    @Test
    fun aHalfWrittenCaptureIsNotOne() {
        folder.root.resolve("pending").mkdirs()
        folder.root.resolve("pending/x.tmp").writeText("cut")
        assertTrue(outbox().all().isEmpty())
    }
}
