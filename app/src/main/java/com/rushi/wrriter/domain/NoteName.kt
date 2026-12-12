package com.rushi.wrriter.domain

/** The result of checking a name someone typed for a note. */
sealed interface NoteNameCheck {
    /** [title] is the name to use: trimmed and without a trailing ".md". */
    data class Ok(val title: String) : NoteNameCheck

    data class Problem(val message: String) : NoteNameCheck
}

/**
 * A note's name is its file name, and vaults are shared with other apps and
 * computers (the desktop app runs on Windows), so names that Windows or sync
 * tools reject are refused here instead of failing later.
 */
object NoteName {
    private const val MAX_LENGTH = 120
    private val forbidden = setOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')

    fun check(input: String): NoteNameCheck =
        checkName(input.trim().removeSuffix(".md").removeSuffix(".MD").trim())

    /** The same rules, for a folder name, which keeps a trailing ".md". */
    fun checkFolder(input: String): NoteNameCheck = checkName(input.trim())

    private fun checkName(title: String): NoteNameCheck {
        return when {
            title.isEmpty() -> NoteNameCheck.Problem("Type a name.")
            title.any { it in forbidden || it.isISOControl() } ->
                NoteNameCheck.Problem("Names can't contain \\ / : * ? \" < > |")
            title.startsWith(".") -> NoteNameCheck.Problem("Names can't start with a dot.")
            title.endsWith(".") -> NoteNameCheck.Problem("Names can't end with a dot.")
            title.length > MAX_LENGTH -> NoteNameCheck.Problem("That name is too long.")
            else -> NoteNameCheck.Ok(title)
        }
    }
}
