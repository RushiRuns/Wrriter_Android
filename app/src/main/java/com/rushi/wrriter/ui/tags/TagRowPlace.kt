package com.rushi.wrriter.ui.tags

/** Where in a note the tag row goes: after its "# Title" line, or null if it
 *  doesn't start with one that has a line below it. */
fun tagRowPlace(body: String, isTitle: (String) -> Boolean): Int? {
    val end = body.indexOf('\n')
    if (end < 0 || !isTitle(body.substring(0, end).trim())) return null
    return end + 1
}
