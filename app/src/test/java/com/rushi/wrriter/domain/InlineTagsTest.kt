package com.rushi.wrriter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The desktop app has the same cases (inline-tags.test.ts), so both read a note alike. */
class InlineTagsTest {
    private fun tags(text: String) = InlineTags.find(text).map { it.tag }

    @Test
    fun foundAtTheStartOfALineAfterASpaceAndAfterABracket() {
        assertEquals(listOf("one", "two/three", "four", "five"), tags("#one and #two/three (#four) end #five."))
        assertEquals(listOf("six"), tags("## Heading with #six"))
        assertEquals(listOf("काम"), tags("हिन्दी #काम"))
    }

    @Test
    fun needALetterAndASpaceBeforeThem() {
        assertEquals(emptyList<String>(), tags("issue #12, site.com/#top, a#b, \\#no, # heading, #//"))
    }

    @Test
    fun notReadFromCodeCommentsLinksOrProperties() {
        val text = listOf(
            "---", "colour: \" #front\"", "---",
            "`#code` and ``a ` #more``", "<!-- #comment -->",
            "```", "#fenced", "```",
            "- ```", "  #in-list", "  ```",
            "[[Note #wiki]] [a #label](#anchor) $$ #math $$",
            "#yes",
        ).joinToString("\n")
        assertEquals(listOf("label", "yes"), tags(text))
    }

    @Test
    fun joinTheListedTagsWithoutRepeats() {
        assertEquals(listOf("Work", "home"), NoteTags.of("---\ntags: [Work]\n---\n#work #home #Home\n"))
    }

    @Test
    fun renamedAndRemovedWithTheListedOnesKeepingTheRest() {
        val note = "---\ntags: [work, home]\n---\n\nAsk about #work/plan and #work.\n"
        assertEquals(
            "---\ntags: [office, home]\n---\n\nAsk about #office/plan and #office.\n",
            NoteTags.rename(note, "work", "office"),
        )
        assertEquals("---\ntags: [home]\n---\n\nAsk about work/plan and work.\n", NoteTags.delete(note, "work"))
        assertEquals(note, NoteTags.delete(note, "none"))
    }

    @Test
    fun propertiesBlockIsWrittenLikeTheDesktop() {
        assertEquals("---\ntags:\n  - a\n---\n", NoteTags.withListed("", listOf("a")))
        assertEquals(
            "---\ncreated: x\ntags:\n  - a\n---\n",
            NoteTags.withListed("---\ncreated: x\n---\n", listOf("a")),
        )
        assertEquals(
            "---\ntags:\n- b\n- c\nstatus: done\n---\n\n",
            NoteTags.withListed("---\ntags:\n- a\nstatus: done\n---\n\n", listOf("b", "c")),
        )
        assertNull(NoteTags.withListed("---\ntags: [a\n---\n", listOf("b")))
    }

    @Test
    fun coloursIgnoreCapitals() {
        assertEquals(InlineTags.colorIndex("Work"), InlineTags.colorIndex("#work"))
    }
}
