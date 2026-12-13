package com.rushi.wrriter.domain

import com.rushi.wrriter.domain.markdown.MarkdownHighlighter
import com.rushi.wrriter.domain.markdown.MarkdownStyle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The two small lines under a note's title in a list. */
object NoteListText {
    private const val MAX_PREVIEW_LENGTH = 160

    private val time = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
    private val dayAndMonth = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    private val fullDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

    private val editorDate = DateTimeFormatter.ofPattern("d MMMM yyyy 'at' HH:mm", Locale.ENGLISH)

    private val listMarker = Regex("""^([-*+]\s+(\[[ xX]]\s+)?|\d+[.)]\s+)""")
    private val strikeAndHighlight = Regex("""~~|==""")

    /** The " (2)" a file gets when its name is already taken. */
    private val copyNumber = Regex(""" \(\d+\)$""")

    /** The first line of real text, without Markdown signs. A first-line heading
     *  that only repeats [title] is skipped, since the list already shows it. */
    fun preview(content: String, title: String): String {
        var isFirst = true
        for (raw in FrontMatter.split(content).body.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val isTitle = isFirst && isTitleHeading(line, title)
            isFirst = false
            if (isTitle) continue
            // A ``` line only opens or closes a code block.
            if (line.startsWith("```") || line.startsWith("~~~")) continue
            val plain = withoutSyntax(line)
                .replace(listMarker, "")
                .replace(strikeAndHighlight, "")
                .trim()
            if (plain.isNotEmpty()) return plain.take(MAX_PREVIEW_LENGTH)
        }
        return ""
    }

    /** [line] as the editor shows it, without its formatting characters. */
    private fun withoutSyntax(line: String): String {
        val hidden = BooleanArray(line.length)
        MarkdownHighlighter.highlight(line)
            .filter { it.style == MarkdownStyle.SYNTAX }
            .forEach { span -> for (i in span.start until span.end) hidden[i] = true }
        return line.filterIndexed { i, _ -> !hidden[i] }
    }

    /** True if [line] is a top heading that says the note's own [title]. */
    fun isTitleHeading(line: String, title: String): Boolean {
        if (!line.startsWith("# ")) return false
        val heading = line.substring(2).trim()
        // A file name can't hold some signs a heading can, such as a colon.
        return letters(heading).let { it == letters(title) || it == letters(title.replace(copyNumber, "")) } &&
            letters(heading).isNotEmpty() || heading == title
    }

    private fun letters(text: String) = text.filter { it.isLetterOrDigit() }.lowercase()

    /** The line above an open note: "17 October 2026 at 08:12". */
    fun editorDate(updatedAt: Instant, zone: ZoneId): String =
        if (updatedAt.toEpochMilli() <= 0L) "" else editorDate.format(updatedAt.atZone(zone))

    /** "08:12" today, "Yesterday", "9 Oct" this year, "9 Oct 2025" before that. */
    fun date(updatedAt: Instant, now: Instant, zone: ZoneId): String {
        // A file whose provider reports no modified time comes through as zero.
        if (updatedAt.toEpochMilli() <= 0L) return ""
        val then = updatedAt.atZone(zone)
        val today = now.atZone(zone).toLocalDate()
        val day = then.toLocalDate()
        return when {
            day == today -> time.format(then)
            day == today.minusDays(1) -> "Yesterday"
            day.year == today.year -> dayAndMonth.format(then)
            else -> fullDate.format(then)
        }
    }
}
