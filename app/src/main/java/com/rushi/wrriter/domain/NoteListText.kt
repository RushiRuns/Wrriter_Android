package com.rushi.wrriter.domain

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

    private val wikiLink = Regex("""\[\[([^\[\]\n]+?)]]""")
    private val lineMarker = Regex("""^(#{1,6}\s+|>\s*|[-*+]\s+(\[[ xX]]\s+)?|\d+\.\s+)""")
    private val inlineMarker = Regex("""\*\*|__|~~|==|`""")

    /** The " (2)" a file gets when its name is already taken. */
    private val copyNumber = Regex(""" \(\d+\)$""")

    /** The first line of real text, without Markdown signs. A first-line heading
     *  that only repeats [title] is skipped, since the list already shows it. */
    fun preview(content: String, title: String): String {
        var isFirst = true
        for (raw in content.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val heading = if (isFirst && line.startsWith("# ")) line.substring(2).trim() else null
            val isTitle = heading != null && (heading == title || heading == title.replace(copyNumber, ""))
            isFirst = false
            if (isTitle) continue
            val plain = line
                .replace(lineMarker, "")
                .replace(wikiLink) { it.groupValues[1].substringAfter('|') }
                .replace(inlineMarker, "")
                .trim()
            if (plain.isNotEmpty()) return plain.take(MAX_PREVIEW_LENGTH)
        }
        return ""
    }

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
