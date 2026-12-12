package com.rushi.wrriter.domain.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinksTest {
    private fun found(line: String) = Links.findBare(line).map { line.substring(it) }

    @Test
    fun findsAddressesInASentence() {
        assertEquals(listOf("https://a.com/x?y=1&z=2"), found("see https://a.com/x?y=1&z=2 now"))
        assertEquals(listOf("www.example.com"), found("go to www.example.com."))
        assertEquals(listOf("https://a.com", "http://b.com"), found("(https://a.com), http://b.com!"))
    }

    @Test
    fun keepsBracketsThatBelongToTheAddress() {
        val wiki = "https://en.wikipedia.org/wiki/Rust_(language)"
        assertEquals(listOf(wiki), found(wiki))
        assertEquals(listOf(wiki), found("($wiki)"))
        assertEquals(listOf("https://a.com/x_y"), found("**https://a.com/x_y**"))
    }

    @Test
    fun leavesHalfAddressesAndEmailsAlone() {
        assertEquals(emptyList<String>(), found("https:// and www. and me@www.com and foo.www.com"))
    }

    @Test
    fun onlySafeAddressesAreOpened() {
        assertEquals("https://a.com", Links.webAddress("https://a.com"))
        assertEquals("https://www.a.com", Links.webAddress("www.a.com"))
        assertEquals("mailto:a@b.com", Links.webAddress("mailto:a@b.com"))
        assertNull(Links.webAddress("javascript:alert(1)"))
        assertNull(Links.webAddress("file:///sdcard/x"))
        assertNull(Links.webAddress("../attachments/a.pdf"))
    }

    @Test
    fun aLinkToAMarkdownFileIsALinkToANote() {
        assertEquals("My note", Links.noteTarget("../Inbox/My%20note.md#top"))
        assertEquals("C++ tips", Links.noteTarget("C++%20tips.md"))
        assertNull(Links.noteTarget("https://a.com/README.md"))
        assertNull(Links.noteTarget("photo.png"))
    }

    @Test
    fun addedCharactersShiftPositionsAfterThem() {
        // "ab link" with room made before the "l" at 3.
        val insertions = ShownText(listOf(Replacement(3, 3, 1)))
        assertEquals(2, insertions.character(2))
        assertEquals(4, insertions.character(3))
        assertEquals(3, insertions.cursor(3))
        assertEquals(5, insertions.cursor(4))
        for (offset in 0..7) assertEquals(offset, insertions.original(insertions.cursor(offset)))
        // Just after the icon is still just before the link.
        assertEquals(3, insertions.original(4))
    }
}
