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
    private const val ATTACHMENTS = "attachments"
    private val forbidden = setOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')
    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm")

    /** A folder a capture can go into. [path] is from the vault's top folder,
     *  which is "" itself; [depth] is how far to indent it. */
    data class Choice(val path: String, val name: String, val depth: Int)

    /** Inbox first, whether or not it has been made yet, then the vault's own
     *  top folder and every folder in it but the one holding attachments. */
    fun choices(tree: FolderNode): List<Choice> {
        val result = mutableListOf(Choice(FOLDER, FOLDER, 0), Choice("", tree.name, 0))
        fun add(folder: FolderNode, parent: String, depth: Int) {
            val path = if (parent.isEmpty()) folder.name else "$parent/${folder.name}"
            val isAttachments = parent.isEmpty() && folder.name.equals(ATTACHMENTS, ignoreCase = true)
            if (isAttachments) return
            // Inbox is listed already; what is inside it is still added.
            if (!path.equals(FOLDER, ignoreCase = true)) result += Choice(path, folder.name, depth)
            folder.children.forEach { add(it, path, depth + 1) }
        }
        tree.children.forEach { add(it, "", 0) }
        return result
    }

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
