package com.rushi.wrriter.ui.navigation

import android.net.Uri

/**
 * The phone app's navigation shape: a single back-stack of full screens
 * (Vaults -> Notes -> Editor), unlike the desktop's side-by-side panes.
 * See the Android-vs-desktop layout notes for why.
 */
sealed interface WrriterDestination {
    val route: String

    data object VaultList : WrriterDestination {
        override val route = "vaults"
    }

    /** One folder of a vault; a null [folderId] is its top folder. */
    data class NoteList(val vaultId: String, val folderId: String? = null) : WrriterDestination {
        // folderId is a content:// URI, so it is encoded like noteId below.
        override val route = "vaults/$vaultId/notes" +
            folderId?.let { "?folderId=${Uri.encode(it)}" }.orEmpty()

        companion object {
            const val ROUTE_PATTERN = "vaults/{vaultId}/notes?folderId={folderId}"
            const val ARG_VAULT_ID = "vaultId"
            const val ARG_FOLDER_ID = "folderId"
        }
    }

    /** [vaultId] is the vault the note is in, which links between notes need. */
    data class Editor(val noteId: String, val vaultId: String = "") : WrriterDestination {
        // noteId is a content:// URI (it has its own slashes and colons), so it must
        // be percent-encoded to stay inside one {noteId} path segment.
        override val route = "notes/${Uri.encode(noteId)}/edit?vaultId=${Uri.encode(vaultId)}"

        companion object {
            const val ROUTE_PATTERN = "notes/{noteId}/edit?vaultId={vaultId}"
            const val ARG_NOTE_ID = "noteId"
            const val ARG_VAULT_ID = "vaultId"
        }
    }
}
