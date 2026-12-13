package com.rushi.wrriter.domain

/** Where in a vault the app was left, to open there again: the folder being
 *  listed (null is "Notes") and the note open over it, if one was. */
data class Place(val folderId: String? = null, val noteId: String? = null)
