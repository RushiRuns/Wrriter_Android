package com.rushi.wrriter.domain

/** A folder of markdown files the user opened as a vault. On Android this is a
 *  SAF (Storage Access Framework) tree URI rather than a raw path; `uri` is stored
 *  as a String because Android persists SAF permissions by URI string. */
data class Vault(
    val id: String,
    val name: String,
    val uri: String,
)
