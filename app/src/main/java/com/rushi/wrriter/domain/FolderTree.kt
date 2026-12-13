package com.rushi.wrriter.domain

/** A folder and everything under it, as the sidebar shows it. A null [id] is the
 *  vault's top folder. [noteCount] counts only the notes directly inside. */
data class FolderNode(
    val id: String?,
    val name: String,
    val noteCount: Int,
    val children: List<FolderNode>,
)

/** One line of the sidebar's folder list. [depth] is 0 for the top level. */
data class FolderTreeRow(val folder: FolderNode, val depth: Int)

object FolderTree {
    /** The notes in [folder] and every folder under it. */
    fun allNotes(folder: FolderNode): Int = folder.noteCount + folder.children.sumOf(::allNotes)

    /** The folders under [root] that can be seen, in order: a folder's own
     *  folders show only if it is in [expanded]. */
    fun visibleRows(root: FolderNode, expanded: Set<String>): List<FolderTreeRow> {
        val rows = mutableListOf<FolderTreeRow>()
        fun add(folder: FolderNode, depth: Int) {
            rows += FolderTreeRow(folder, depth)
            if (folder.id in expanded) folder.children.forEach { add(it, depth + 1) }
        }
        root.children.forEach { add(it, 0) }
        return rows
    }

    /** The ids of the folders that have to be open for [id] to be seen. */
    fun parentsOf(root: FolderNode, id: String): List<String> {
        fun find(folder: FolderNode, path: List<String>): List<String>? {
            if (folder.id == id) return path
            val next = folder.id?.let { path + it } ?: path
            return folder.children.firstNotNullOfOrNull { find(it, next) }
        }
        return find(root, emptyList()).orEmpty()
    }
}
