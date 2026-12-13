package com.rushi.wrriter.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class FrontMatterTest {
    private val header = "---\ntitle: \"A: B\"\ntags: []\n---\n"

    @Test
    fun theBlockIsSetAsideAndPutBackExactly() {
        val content = header + "\n# A: B\n\nText\n---\n"
        val parts = FrontMatter.split(content)
        assertEquals(header + "\n", parts.header)
        assertEquals("# A: B\n\nText\n---\n", parts.body)
        assertEquals(content, FrontMatter.join(parts.header, parts.body))
    }

    @Test
    fun aDividingLineIsNotABlock() {
        for (text in listOf("---\nJust text\n---\nmore", "---\n\nnote: this\n---\n", "text\n" + header, "---\nopen: never closed\n")) {
            assertEquals("", FrontMatter.split(text).header)
        }
    }

    @Test
    fun textTypedAfterABlockWithNoLastNewlineStartsOnItsOwnLine() {
        val parts = FrontMatter.split(header.trimEnd())
        assertEquals("", parts.body)
        assertEquals(header.trimEnd(), FrontMatter.join(parts.header, ""))
        assertEquals(header + "x", FrontMatter.join(parts.header, "x"))
    }

    @Test
    fun theListPreviewAndSearchSkipIt() {
        val content = header + "# A: B\nHello"
        // The file is "A- B", as a name can't hold a colon.
        assertEquals("Hello", NoteListText.preview(content, "A- B"))
        assertEquals(false, NoteSearch.match("x", content, listOf("Hello"))?.snippet?.contains("tags"))
    }
}
