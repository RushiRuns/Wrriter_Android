package com.rushi.wrriter.data

import android.net.Uri
import com.rushi.wrriter.domain.FolderContents
import com.rushi.wrriter.domain.Note
import com.rushi.wrriter.domain.SearchResults
import com.rushi.wrriter.domain.Vault
import kotlinx.coroutines.flow.Flow

/**
 * The contract every screen talks to. [SafVaultRepository] reads and writes the
 * vault's .md files through the Storage Access Framework, the same way the desktop
 * app's SafeWriter/VaultReader never let the UI touch disk directly.
 */
interface VaultRepository {
    fun observeVaults(): Flow<List<Vault>>

    /** The subfolders and notes directly inside one folder. A null [folderId]
     *  means the vault's top folder. */
    fun observeFolder(vaultId: String, folderId: String? = null): Flow<FolderContents>

    suspend fun getNote(noteId: String): Note?

    /** The note's raw file text, decoded (BOM stripped, CRLF normalized to LF) for
     *  editing. [saveNoteContent] re-encodes with whatever shape this note's file
     *  actually had. */
    suspend fun readNoteContent(noteId: String): String?

    /** Writes [content] back, byte-preserving: the file's original line-ending
     *  style and BOM (captured by the last [readNoteContent] call for this note)
     *  are restored, not just whatever happens to be convenient. Returns false if
     *  the write failed. */
    suspend fun saveNoteContent(noteId: String, content: String): Boolean

    /** Registers [treeUri] (from the SAF folder picker) as a vault. The caller is
     *  responsible for having already requested the picker; this just persists it. */
    fun addVault(treeUri: Uri): Vault

    /** Creates a note in [folderId], or in the vault's top folder if null. */
    suspend fun createNote(vaultId: String, folderId: String? = null, title: String = "Untitled"): Note?

    /** Renames the note's file to "[newTitle].md". The file's text is not touched.
     *  A renamed file can get a new id, so callers must switch to the id in
     *  [RenameResult.Renamed]. [newTitle] should already have passed
     *  [com.rushi.wrriter.domain.NoteName.check]. */
    suspend fun renameNote(noteId: String, newTitle: String): RenameResult

    /** Searches every note in the vault, in all folders, by name and text. Results
     *  are emitted as they are found, so collect it with a collector that is
     *  cancelled when the query changes. See [com.rushi.wrriter.domain.NoteSearch]
     *  for what counts as a match. */
    fun searchNotes(vaultId: String, query: String): Flow<SearchResults>

    /** Permanently deletes the note's file; there is no trash to restore it
     *  from. Returns false if it couldn't be deleted. */
    suspend fun deleteNote(noteId: String): Boolean
}

sealed interface RenameResult {
    /** [note] is the renamed note; its id may differ from the old one. */
    data class Renamed(val note: Note) : RenameResult

    /** Another note in the same folder already has that name. */
    data object NameTaken : RenameResult

    data object Failed : RenameResult
}
