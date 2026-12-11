package com.rushi.wrriter.domain

/** A folder inside a vault. `id` is its SAF document URI, kept as a String. */
data class Folder(
    val id: String,
    val name: String,
)

/** What sits directly inside one folder of a vault. `name` is that folder's own name. */
data class FolderContents(
    val name: String,
    val folders: List<Folder>,
    val notes: List<Note>,
)
