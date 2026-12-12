package com.rushi.wrriter.domain.markdown

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownHighlighterTest {

    /** The pieces of [text] that were given [style]. */
    private fun styled(text: String, style: MarkdownStyle): List<String> =
        MarkdownHighlighter.highlight(text)
            .filter { it.style == style }
            .map { text.substring(it.start, it.end) }

    @Test
    fun `headings are styled by level`() {
        val text = "# One\n## Two\n### Three\n#### Four"

        assertEquals(listOf("# One"), styled(text, MarkdownStyle.HEADING_1))
        assertEquals(listOf("## Two"), styled(text, MarkdownStyle.HEADING_2))
        assertEquals(listOf("### Three"), styled(text, MarkdownStyle.HEADING_3))
        assertEquals(listOf("#### Four"), styled(text, MarkdownStyle.HEADING_MINOR))
        assertEquals(listOf("# ", "## ", "### ", "#### "), styled(text, MarkdownStyle.SYNTAX))
    }

    @Test
    fun `a hashtag is not a heading`() {
        assertEquals(emptyList<MarkdownSpan>(), MarkdownHighlighter.highlight("#tag and a # sign"))
    }

    @Test
    fun `bold and italic work with stars and underscores`() {
        val text = "**a** __b__ *c* _d_"

        assertEquals(listOf("**a**", "__b__"), styled(text, MarkdownStyle.BOLD))
        assertEquals(listOf("*c*", "_d_"), styled(text, MarkdownStyle.ITALIC))
    }

    @Test
    fun `bold and italic can be combined`() {
        assertEquals(listOf("***both***"), styled("***both***", MarkdownStyle.BOLD))
        assertEquals(listOf("***both***"), styled("***both***", MarkdownStyle.ITALIC))

        val nested = "**bold _and italic_**"
        assertEquals(listOf(nested), styled(nested, MarkdownStyle.BOLD))
        assertEquals(listOf("_and italic_"), styled(nested, MarkdownStyle.ITALIC))
    }

    @Test
    fun `sums, snake case and escaped stars are left alone`() {
        val text = "2 * 3 * 4\nsnake_case_name\n\\*not italic\\*"

        assertEquals(emptyList<MarkdownSpan>(), MarkdownHighlighter.highlight(text))
    }

    @Test
    fun `list markers are found and a star bullet is not italic`() {
        val text = "- one\n* two with *emphasis*\n12. three\n-not a list"

        assertEquals(listOf("-", "*", "12."), styled(text, MarkdownStyle.LIST_MARKER))
        assertEquals(listOf("*emphasis*"), styled(text, MarkdownStyle.ITALIC))
    }

    @Test
    fun `nothing is formatted inside inline code`() {
        val text = "run `a **b** _c_` now"

        assertEquals(listOf("`a **b** _c_`"), styled(text, MarkdownStyle.CODE))
        assertEquals(emptyList<String>(), styled(text, MarkdownStyle.BOLD))
        assertEquals(emptyList<String>(), styled(text, MarkdownStyle.ITALIC))
    }

    @Test
    fun `nothing is formatted inside a code block`() {
        val text = "```\n# comment\n**x**\n```\n**bold**"

        assertEquals(listOf("```", "# comment", "**x**", "```"), styled(text, MarkdownStyle.CODE_BLOCK))
        assertEquals(emptyList<String>(), styled(text, MarkdownStyle.HEADING_1))
        assertEquals(listOf("**bold**"), styled(text, MarkdownStyle.BOLD))
    }

    @Test
    fun `links to other notes are found whole`() {
        val text = "See [[Trip plan]] and [[snake_case_name|label]] now"

        assertEquals(listOf("[[Trip plan]]", "[[snake_case_name|label]]"), styled(text, MarkdownStyle.LINK))
        assertEquals(emptyList<String>(), styled(text, MarkdownStyle.ITALIC))
    }

    @Test
    fun `single brackets and empty links are not links`() {
        assertEquals(emptyList<String>(), styled("[not] a [[]] link", MarkdownStyle.LINK))
    }

    @Test
    fun `the fences of a code block are syntax and name the language`() {
        val text = "```kotlin\nval x = 1\n```"

        assertEquals(listOf("```", "```"), styled(text, MarkdownStyle.SYNTAX))
        assertEquals(listOf("kotlin"), styled(text, MarkdownStyle.CODE_LABEL))
    }

    @Test
    fun `quotes are styled and their marker is syntax`() {
        val text = "> said **so**"

        assertEquals(listOf(text), styled(text, MarkdownStyle.QUOTE))
        assertEquals(listOf("> ", "**", "**"), styled(text, MarkdownStyle.SYNTAX))
    }

    @Test
    fun `a named note link shows only its words`() {
        val text = "see [[Trip|the plan]]"

        assertEquals(listOf("[[Trip|the plan]]"), styled(text, MarkdownStyle.LINK))
        assertEquals(listOf("[[Trip|", "]]"), styled(text, MarkdownStyle.SYNTAX))
    }

    @Test
    fun `web links show only their words`() {
        val text = "[docs](https://a.com/x_y_z) and ![photo](p.png)"

        assertEquals(listOf("docs"), styled(text, MarkdownStyle.WEB_LINK))
        assertEquals(listOf("[", "](https://a.com/x_y_z)"), styled(text, MarkdownStyle.SYNTAX))
        assertEquals(emptyList<String>(), styled(text, MarkdownStyle.ITALIC))
    }
}
