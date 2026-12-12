package com.rushi.wrriter.domain.markdown

import com.rushi.wrriter.domain.Attachments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlocksTest {
    private fun table(text: String) = Blocks.find(text).single() as TableBlock

    private fun words(table: TableBlock) = table.rows.map { row -> row.map { it.text } }

    @Test
    fun aTableRunsFromItsHeaderToItsLastRow() {
        val text = "Before\n\n| Name | Qty |\n| :--- | --: |\n| Ink | 2 |\n| Pen \\| nib | |\n\nAfter"
        val table = table(text)
        assertEquals("| Name | Qty |\n| :--- | --: |\n| Ink | 2 |\n| Pen \\| nib | |", text.substring(table.start, table.end))
        assertEquals(listOf(listOf("Name", "Qty"), listOf("Ink", "2"), listOf("Pen | nib", "")), words(table))
        assertEquals(listOf(CellAlign.LEFT, CellAlign.RIGHT), table.aligns)
    }

    @Test
    fun aCellKnowsWhereItIsWritten() {
        val text = "x\n| a | bb |\n| - | - |\n| c |  |"
        val rows = table(text).rows
        assertEquals("x\n| a", text.substring(0, rows[0][0].cursor))
        assertEquals("x\n| a | bb", text.substring(0, rows[0][1].cursor))
        assertTrue(text.substring(0, rows[1][1].cursor).endsWith("| c | "))
    }

    @Test
    fun theWidthsCommentBelongsToItsTable() {
        val text = "<!-- wr-cols: 140 220 -->\n| a | b |\n|---|---|\n| 1 | 2 |"
        assertEquals(0, table(text).start)
        assertEquals(text.length, table(text).end)
    }

    @Test
    fun windowsLineEndingsStayOutOfTheCells() {
        val table = table("| a |\r\n| - |\r\n| b |\r\n")
        assertEquals(listOf(listOf("a"), listOf("b")), words(table))
    }

    @Test
    fun shortRowsAreFilledOut() {
        assertEquals(listOf(listOf("a", "b"), listOf("c", "")), words(table("| a | b |\n|---|---|\n| c |")))
    }

    @Test
    fun barsAloneAreNotATable() {
        assertTrue(Blocks.find("| not | a table |\nplain").isEmpty())
        assertTrue(Blocks.find("```\n| a |\n|---|\n```").isEmpty())
    }

    @Test
    fun aCellReadsWithoutItsFormattingCharacters() {
        val inline = InlineText.of("**bold** and `code`<br># not a heading")
        assertEquals("bold and code\n# not a heading", inline.text)
        assertEquals(
            listOf("bold" to MarkdownStyle.BOLD, "code" to MarkdownStyle.CODE).toSet(),
            inline.spans.map { inline.text.substring(it.start, it.end) to it.style }.toSet(),
        )
    }

    @Test
    fun aBlockShownAsOneCharacterKeepsPlacesInStep() {
        // Six characters from 2 to 8 stand as one, then an icon at 10.
        val shown = ShownText(listOf(Replacement(2, 8, 1), Replacement(10, 10, 1)))
        assertEquals(2, shown.cursor(2))
        assertEquals(2, shown.cursor(5))
        assertEquals(3, shown.cursor(8))
        assertEquals(5, shown.cursor(10))
        assertEquals(6, shown.character(10))
        assertEquals(8, shown.original(3))
        assertEquals(2, shown.original(2))
        assertEquals(10, shown.original(6))
        for (offset in listOf(0, 1, 2, 8, 9, 10, 11, 12)) assertEquals(offset, shown.original(shown.cursor(offset)))
    }

    @Test
    fun aPictureOnItsOwnLineIsABlock() {
        val text = "a\n![Cat \\] 1|150|center](../attachments/big%20cat+1.png)\nb ![not](x.png)\n![doc](report.pdf)"
        val image = Blocks.find(text).single() as ImageBlock
        assertEquals("Cat ] 1", image.alt)
        assertEquals("../attachments/big cat+1.png", image.path)
        assertEquals(150, image.width)
        assertEquals(CellAlign.CENTER, image.align)
        assertEquals(2, image.start)
    }

    @Test
    fun aWebPictureKeepsItsAddress() {
        val image = Blocks.find("![](https://example.com/a%20b.svg?x=1 \"title\")").single() as ImageBlock
        assertEquals("https://example.com/a%20b.svg?x=1", image.path)
        assertEquals(null, image.width)
        assertEquals(CellAlign.LEFT, image.align)
    }

    @Test
    fun aPictureIsFoundFromItsNotesFolder() {
        val root = "primary:Docs/Vault"
        val note = "$root/Sub/a.md"
        assertEquals("$root/attachments/c.png", Attachments.resolve(root, note, "../attachments/c.png"))
        assertEquals("$root/Sub/c.png", Attachments.resolve(root, note, "./c.png"))
        assertEquals("$root/c.png", Attachments.resolve(root, note, "/c.png"))
        assertEquals(null, Attachments.resolve(root, note, "../../c.png"))
        assertEquals(null, Attachments.resolve(root, "primary:Docs/VaultTwo/a.md", "c.png"))
        assertEquals("primary:x.png", Attachments.resolve("primary:", "primary:Vault/a.md", "../x.png"))
    }

    @Test
    fun theCodeToCopyIsWhatIsBetweenTheFences() {
        val text = "a\n```python\nx = 1\n\n  y\n```\nb\n~~~\nopen"
        assertEquals(listOf(CodeBlock(2, "x = 1\n\n  y"), CodeBlock(29, "open")), Blocks.code(text))
    }
}
