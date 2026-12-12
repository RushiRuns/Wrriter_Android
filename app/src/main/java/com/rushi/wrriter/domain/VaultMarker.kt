package com.rushi.wrriter.domain

/**
 * The desktop app's `.wrriter/vault.json`, which holds the id that tells two
 * devices they have the same vault. It is written the way the desktop writes it,
 * since the file travels between them.
 */
object VaultMarker {
    const val FOLDER = ".wrriter"
    const val FILE = "vault.json"

    private val vaultId = Regex(""""vaultId"\s*:\s*"([^"\\]*)"""")

    fun content(id: String): String = "{\n  \"version\": 1,\n  \"vaultId\": \"$id\"\n}"

    /** The id in the file's [text], or null if there is none to be had. */
    fun idIn(text: String): String? = vaultId.find(text)?.groupValues?.get(1)?.trim()?.ifEmpty { null }

    /** Whether the folder [inner] is somewhere inside [outer]. Both are storage
     *  ids such as "primary:Documents/Notes"; like Windows, case is ignored. */
    fun isInside(inner: String, outer: String): Boolean {
        val prefix = if (outer.endsWith(":") || outer.endsWith("/")) outer else "$outer/"
        return inner.length > prefix.length && inner.startsWith(prefix, ignoreCase = true)
    }
}
