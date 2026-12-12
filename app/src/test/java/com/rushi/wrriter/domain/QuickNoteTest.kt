package com.rushi.wrriter.domain

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickNoteTest {
    private val now = LocalDateTime.of(2026, 12, 12, 9, 5)

    private fun name(title: String, body: String = "") = QuickNote.fileName(title, body, now)

    @Test
    fun inboxComesFirstAndAttachmentsAreLeftOut() {
        fun folder(name: String, vararg children: FolderNode) = FolderNode(name, name, 0, children.toList())
        val tree = folder(
            "Vault",
            folder("attachments"),
            folder("Inbox", folder("Old")),
            folder("Watch later", folder("attachments")),
        )
        assertEquals(
            listOf("Inbox", "", "Inbox/Old", "Watch later", "Watch later/attachments"),
            QuickNote.choices(tree).map { it.path },
        )
        assertEquals("Vault", QuickNote.choices(tree)[1].name)
    }

    @Test
    fun theTitleNamesTheNote() {
        assertEquals("Groceries", name("  Groceries ", "milk"))
    }

    @Test
    fun withoutATitleTheFirstLineDoes() {
        assertEquals("call the bank", name("", "- call the bank\nsecond line"))
    }

    @Test
    fun withNeitherTheDateAndTimeDo() {
        assertEquals("Quick note 2026-12-12 09.05", name("", "\nlater line"))
        assertEquals("Quick note 2026-12-12 09.05", name(" / ", ""))
    }

    @Test
    fun charactersAFileCannotHaveAreLeftOutOfTheName() {
        assertEquals("Meet 10 30 today", name("Meet 10:30 / today?"))
        assertEquals("hidden", name(".hidden."))
        assertEquals(60, name("a".repeat(200)).length)
    }

    @Test
    fun theTitleBecomesTheHeading() {
        assertEquals("# Meet 10:30\n\nbring notes\n", QuickNote.content(" Meet 10:30 ", "bring notes\n\n"))
        assertEquals("# Only a title\n\n", QuickNote.content("Only a title", "  "))
        assertEquals("only text\n", QuickNote.content("", "only text"))
    }
}
