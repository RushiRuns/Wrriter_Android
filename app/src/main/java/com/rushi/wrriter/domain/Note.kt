package com.rushi.wrriter.domain

import java.time.Instant

/** A single markdown note inside a vault. `body` is kept out of this summary type on
 *  purpose: list screens only need the fields below, and loading full note bodies for
 *  every row would defeat the point of the SQLite index once that lands. */
data class Note(
    val id: String,
    val vaultId: String,
    val title: String,
    val preview: String,
    val updatedAt: Instant,
    val pinned: Boolean = false,
)
