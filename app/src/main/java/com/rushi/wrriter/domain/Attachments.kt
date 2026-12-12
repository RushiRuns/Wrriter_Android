package com.rushi.wrriter.domain

/**
 * Finds a file a note points at, such as a picture. Works on storage whose
 * document ids are paths ("primary:Documents/Vault/Sub/a.md"), which the phone's
 * own storage and SD cards are.
 */
object Attachments {
    /**
     * The id of what [path] leads to from the note [noteId]. Null if it leads out
     * of the vault whose id is [rootId], or if the ids aren't paths.
     */
    fun resolve(rootId: String, noteId: String, path: String): String? {
        val root = if (rootId.endsWith(':')) rootId else "$rootId/"
        if (!noteId.startsWith(root)) return null
        // A path starting with / is from the vault's top folder.
        val folders = if (path.startsWith('/')) mutableListOf() else {
            noteId.removePrefix(root).split('/').dropLast(1).toMutableList()
        }
        for (part in path.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> folders.removeLastOrNull() ?: return null
                else -> folders.add(part)
            }
        }
        return if (folders.isEmpty()) null else root + folders.joinToString("/")
    }
}
