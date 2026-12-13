package com.rushi.wrriter.domain

/** A tag typed in a note: [start] is its "#" and [end] is just past its name. */
data class InlineTag(val tag: String, val start: Int, val end: Int)

/**
 * A note's tags are those in the `tags` key of its properties block and those typed
 * in its text ("#budget"). The desktop app reads and changes them the same way
 * (src/shared/domain/inline-tags.ts), so the two must be kept alike.
 *
 * A typed tag starts a line or follows a space or "(", and has at least one letter,
 * so "#1", headings and web addresses are not tags. Code, comments, formulas and
 * links are left alone.
 */
object InlineTags {
    private val typed =
        Regex("""(?<![^\s\p{Z}(])#([\p{L}\p{M}\p{N}_/-]*\p{L}[\p{L}\p{M}\p{N}_/-]*)""")
    private val valid = Regex("""[\p{L}\p{M}\p{N}_-]+(?:/[\p{L}\p{M}\p{N}_-]+)*""")
    private val fence = Regex("""^[\s>]*(?:(?:[-*+]|\d+[.)])\s+)?(`{3,}|~{3,})""")

    /** Comments, code, formulas and links, which may hold a "#" that is not a tag. */
    private val notText = listOf(
        Regex("""<!--[\s\S]*?-->"""),
        Regex("""(`+)[\s\S]*?\1"""),
        Regex("""\$\$[\s\S]*?\$\$"""),
        Regex("""\[\[[^\]\n]*]]"""),
        Regex("""]\([^)\n]*\)"""),
    )

    fun find(text: String): List<InlineTag> {
        if ('#' !in text) return emptyList()
        return typed.findAll(masked(text)).mapNotNull { match ->
            val tag = match.groupValues[1].trimEnd('/')
            if (!isValid(tag)) return@mapNotNull null
            InlineTag(tag, match.range.first, match.range.first + 1 + tag.length)
        }.toList()
    }

    /** [text] with everything that can't hold a tag turned into spaces, so places stay. */
    private fun masked(text: String): String {
        fun blank(part: String) =
            String(CharArray(part.length) { if (part[it] == '\n' || part[it] == '\r') part[it] else ' ' })

        val lines = text.split('\n').toMutableList()
        fun bare(i: Int) = lines[i].removeSuffix("\r").removePrefix("﻿")

        // The properties block.
        if (bare(0) == "---") {
            val close = (1..lines.lastIndex).firstOrNull { bare(it) == "---" || bare(it) == "..." }
            if (close != null) for (i in 0..close) lines[i] = blank(lines[i])
        }

        var open = ""
        for (i in lines.indices) {
            val marker = fence.find(lines[i])?.groupValues?.get(1).orEmpty()
            if (open.isNotEmpty()) {
                if (marker.startsWith(open)) open = ""
                lines[i] = blank(lines[i])
            } else if (marker.isNotEmpty()) {
                open = marker
                lines[i] = blank(lines[i])
            }
        }

        return notText.fold(lines.joinToString("\n")) { all, part -> all.replace(part) { blank(it.value) } }
    }

    fun isValid(tag: String): Boolean = valid.matches(tag)

    /** What was typed, without "#" or stray slashes. */
    fun clean(raw: String): String =
        raw.trim().trimStart('#').trim('/').replace(Regex("/+"), "/")

    private fun key(tag: String) = clean(tag).lowercase()

    /** Capitals don't make a different tag. */
    fun same(a: String, b: String): Boolean = key(a) == key(b)

    /** Whether [tag] is [root] or one of the tags inside it. */
    fun isUnder(tag: String, root: String): Boolean =
        key(tag) == key(root) || key(tag).startsWith(key(root) + "/")

    /** The valid tags of [tags] without repeats, each as first spelled. */
    fun unique(tags: Iterable<String>): List<String> =
        tags.map(::clean).filter(::isValid).distinctBy { it.lowercase() }

    /** The tags in what was typed to add them; a space or comma starts the next. */
    fun parse(input: String): List<String> = unique(input.split(Regex("""[,\s]+""")))

    /** [tag]'s new name when [from] becomes [to]; the tags inside it move along. */
    fun renamed(tag: String, from: String, to: String): String {
        if (!isUnder(tag, from)) return tag
        val inside = clean(tag).split('/').drop(clean(from).split('/').size)
        return (listOf(clean(to)) + inside).joinToString("/")
    }

    /** [text] with its typed tags changed. [change] returns a new name, the same
     *  one to leave a tag, or null to drop the "#" and keep the word. */
    fun rewrite(text: String, change: (String) -> String?): String {
        val result = StringBuilder(text)
        // From the end, so earlier places stay right.
        for (found in find(text).asReversed()) {
            val next = change(found.tag)
            if (next == found.tag) continue
            result.replace(found.start, found.end, if (next == null) found.tag else "#$next")
        }
        return result.toString()
    }

    /** Which of the five tag colours is [tag]'s, the same as on the desktop. */
    fun colorIndex(tag: String): Int {
        val hash = clean(tag).lowercase().fold(0) { hash, char -> (hash shl 5) - hash + char.code }
        return (kotlin.math.abs(hash.toLong()) % 5).toInt()
    }
}
