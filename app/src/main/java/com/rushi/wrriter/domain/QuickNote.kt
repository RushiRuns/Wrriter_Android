package com.rushi.wrriter.domain

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * The desktop app's quick capture rules: every capture is a new note in the
 * Inbox folder, named after its title or first line, and by date and time when
 * it has neither.
 */
object QuickNote {
    const val FOLDER = "Inbox"

    private const val MAX_NAME = 60
    private val forbidden = setOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')
    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm")

    /** The file name, without ".md". It is always one that can be used, so a
     *  capture is never held up over a character in its title. */
    fun fileName(title: String, body: String, now: LocalDateTime): String =
        usable(title)
            // Without the signs that make a line a heading, quote or list.
            ?: usable(body.substringBefore('\n').trimStart('#', '>', '-', '*', ' '))
            ?: "Quick note ${now.format(stamp)}"

    /** The note's text. A title is written as its heading, just as typed. */
    fun content(title: String, body: String): String {
        val text = body.trimEnd()
        return when {
            title.isBlank() -> "$text\n"
            text.isEmpty() -> "# ${title.trim()}\n\n"
            else -> "# ${title.trim()}\n\n$text\n"
        }
    }

    private fun usable(text: String): String? = text
        .map { if (it in forbidden || it.isISOControl()) ' ' else it }
        .joinToString("")
        .replace(Regex("\\s+"), " ")
        .trim()
        .trimStart('.', ' ')
        .take(MAX_NAME)
        .trimEnd('.', ' ')
        .ifEmpty { null }
}
