package com.rushi.wrriter.domain.markdown

/** From [start] until [end] of the note is shown as [length] characters instead.
 *  With [cursorAfter], added characters come before a cursor at [start]. */
data class Replacement(val start: Int, val end: Int, val length: Int, val cursorAfter: Boolean = false)

/**
 * Matches places in the note with places in the text on screen, which differs
 * where the editor adds room for an icon or stands a table in one character.
 * [replacements] are in order and don't overlap.
 */
class ShownText(val replacements: List<Replacement>) {
    /** Where the character at [index] of the note is shown. */
    fun character(index: Int): Int {
        var shift = 0
        for (r in replacements) {
            if (r.end <= index) {
                shift += r.length - (r.end - r.start)
            } else {
                if (r.start <= index) return r.start + shift
                break
            }
        }
        return index + shift
    }

    /** Where a cursor at [offset] of the note goes: ahead of an icon there. */
    fun cursor(offset: Int): Int {
        var shift = 0
        for (r in replacements) {
            if (r.start > offset || (r.start == offset && !r.cursorAfter)) break
            if (offset < r.end) return r.start + shift
            shift += r.length - (r.end - r.start)
        }
        return offset + shift
    }

    /** The note offset for a cursor at [shown] in the shown text. */
    fun original(shown: Int): Int {
        var shift = 0
        for (r in replacements) {
            val from = r.start + shift
            if (shown <= from) break
            if (shown < from + r.length) return r.start
            shift += r.length - (r.end - r.start)
        }
        return shown - shift
    }
}
