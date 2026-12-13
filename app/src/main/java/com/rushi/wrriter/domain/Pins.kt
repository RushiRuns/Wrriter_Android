package com.rushi.wrriter.domain

/**
 * The desktop app's `.wrriter/pins.json`: which notes of a vault are pinned, by
 * their path below the vault's top folder. The file travels between devices, so
 * it is read and written exactly as the desktop does.
 */
object Pins {
    const val FILE = "pins.json"

    private val list = Regex(""""pins"\s*:\s*\[""")

    /** The paths in the file's [text], or null if it can't be made out, in which
     *  case it must not be written over. */
    fun parse(text: String): List<String>? {
        var at = (list.find(text) ?: return null).range.last + 1
        val pins = mutableListOf<String>()
        while (at < text.length) {
            val next = text[at]
            when {
                next == ']' -> return pins
                next == ',' || next.isWhitespace() -> at++
                next == '"' -> {
                    val (value, after) = stringAt(text, at) ?: return null
                    pins += value
                    at = after
                }
                else -> return null
            }
        }
        return null
    }

    /** The JSON string starting at [quote], and where the text goes on after it. */
    private fun stringAt(text: String, quote: Int): Pair<String, Int>? {
        val value = StringBuilder()
        var at = quote + 1
        while (at < text.length) {
            val char = text[at]
            if (char == '"') return value.toString() to at + 1
            if (char != '\\') {
                value.append(char)
                at++
                continue
            }
            val escaped = text.getOrNull(at + 1) ?: return null
            if (escaped == 'u') {
                if (at + 6 > text.length) return null
                value.append(text.substring(at + 2, at + 6).toIntOrNull(16)?.toChar() ?: return null)
                at += 6
                continue
            }
            value.append(
                when (escaped) {
                    '"', '\\', '/' -> escaped
                    'b' -> '\b'
                    'f' -> '\u000C'
                    'n' -> '\n'
                    'r' -> '\r'
                    't' -> '\t'
                    else -> return null
                },
            )
            at += 2
        }
        return null
    }

    fun content(pins: List<String>): String {
        val entries = if (pins.isEmpty()) {
            "[]"
        } else {
            pins.joinToString(",\n", prefix = "[\n", postfix = "\n  ]") { "    ${quoted(it)}" }
        }
        return "{\n  \"version\": 1,\n  \"pins\": $entries\n}"
    }

    private fun quoted(value: String): String = buildString {
        append('"')
        for (char in value) {
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char < ' ') append("\\u%04x".format(char.code)) else append(char)
            }
        }
        append('"')
    }

    /** [pins] with [path] pinned or not. */
    fun with(pins: List<String>, path: String, pinned: Boolean): List<String> = when {
        !pinned -> pins - path
        path in pins -> pins
        else -> pins + path
    }

    /** [pins] after the note at [from] was renamed or moved [to] another path, or
     *  deleted (null). As on the desktop, capitals don't count here. */
    fun moved(pins: List<String>, from: String, to: String?): List<String> = pins.mapNotNull { pin ->
        when {
            pin.equals(from, ignoreCase = true) -> to
            // Left behind by an earlier note there; it must not pass to this one.
            to != null && pin.equals(to, ignoreCase = true) -> null
            else -> pin
        }
    }.distinct()

    /** The path of the document [documentId] below the folder [rootId], both
     *  storage ids such as "primary:Documents/Notes"; null if it isn't inside. */
    fun pathIn(rootId: String, documentId: String): String? {
        val prefix = if (rootId.endsWith(":") || rootId.endsWith("/")) rootId else "$rootId/"
        return documentId.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.ifEmpty { null }
    }
}
