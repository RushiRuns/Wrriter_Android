package com.rushi.wrriter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WikiLinksTest {

    @Test
    fun `finds every link with the note it points at`() {
        val text = "a [[One]] b [[Two|shown]] c [[Folder/Three#Heading]] d [[ Four.md ]]"

        assertEquals(listOf("One", "Two", "Three", "Four"), WikiLinks.find(text).map { it.target })
    }

    @Test
    fun `a link's range covers its brackets`() {
        val text = "x [[One]] y"
        val link = WikiLinks.find(text).single()

        assertEquals("[[One]]", text.substring(link.start, link.end))
    }

    @Test
    fun `empty, broken and multi-line links are ignored`() {
        assertTrue(WikiLinks.find("[[]] [[ ]] [one] [[two] [[three\nfour]]").isEmpty())
    }

    @Test
    fun `linkAt finds the link the cursor is in or touching`() {
        val text = "go [[Trip]] now"

        assertNull(WikiLinks.linkAt(text, 1))
        assertNotNull(WikiLinks.linkAt(text, 3))
        assertEquals("Trip", WikiLinks.linkAt(text, 7)!!.target)
        assertNotNull(WikiLinks.linkAt(text, 11))
        assertNull(WikiLinks.linkAt(text, 13))
    }

    @Test
    fun `links matches a note name ignoring case`() {
        assertTrue(WikiLinks.links("see [[trip PLAN]]", "Trip plan"))
        assertFalse(WikiLinks.links("see [[Trip planner]]", "Trip plan"))
        assertFalse(WikiLinks.links("no links here", "Trip plan"))
    }

    @Test
    fun `firstLinkTo gives the line that links`() {
        val text = "first line\n  we booked via [[Trip plan]] today \nlast"

        assertEquals("we booked via [[Trip plan]] today", WikiLinks.firstLinkTo(text, "Trip plan"))
        assertNull(WikiLinks.firstLinkTo(text, "Other"))
    }
}
