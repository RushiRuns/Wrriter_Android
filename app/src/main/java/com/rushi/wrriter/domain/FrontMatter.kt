package com.rushi.wrriter.domain

/**
 * The properties block some notes start with, between two `---` lines. Like the
 * desktop app, this one doesn't show it, and keeps it in the file exactly.
 */
object FrontMatter {
    // The line after the first --- has to name a property, so that a note which
    // only starts with a dividing line is left alone.
    private val block = Regex("""\A---[ \t]*\n(?=[\w"'-][^\n]*?:)(?:[^\n]*\n)*?---[ \t]*(?:\n+|\z)""")

    /** [header] is the block and the blank lines after it, or empty. */
    data class Parts(val header: String, val body: String)

    fun split(content: String): Parts {
        val end = block.find(content)?.range?.last?.plus(1) ?: 0
        return Parts(content.substring(0, end), content.substring(end))
    }

    fun join(header: String, body: String): String =
        if (header.isEmpty() || body.isEmpty() || header.endsWith("\n")) header + body else "$header\n$body"
}
