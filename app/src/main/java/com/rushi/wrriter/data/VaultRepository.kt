package com.rushi.wrriter.data

import android.net.Uri
import com.rushi.wrriter.domain.Folder
import com.rushi.wrriter.domain.FolderContents
import com.rushi.wrriter.domain.FolderNode
import com.rushi.wrriter.domain.Note
import com.rushi.wrriter.domain.Place
import com.rushi.wrriter.domain.SearchHit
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

    /** The vault to show when the app starts: the one used last, or null if
     *  none has been added yet. */
    fun startVaultId(): String?

    /** Records [vaultId] as the one used last. */
    fun rememberVault(vaultId: String)

    /** Where [vaultId] was left. */
    fun lastPlace(vaultId: String): Place

    fun rememberPlace(vaultId: String, place: Place)

    /** [place] without a folder or note that has since been deleted, moved or
     *  renamed elsewhere. */
    suspend fun placeStillThere(place: Place): Place

    /** Whether the note is pinned, as `.wrriter/pins.json` has it. */
    suspend fun isPinned(vaultId: String, noteId: String): Boolean

    /** Pins or unpins a note, for this and every other device with the vault.
     *  Returns false if that couldn't be saved. */
    suspend fun setPinned(vaultId: String, noteId: String, pinned: Boolean): Boolean

    /** The id in the vault's `.wrriter/vault.json`, which is made first if there
     *  is none. Null if there is none to be had: the vault can't be written, or
     *  it sits inside another one or holds one, which the desktop app refuses. */
    suspend fun ensureVaultMarker(vaultId: String): String?

    /** Every folder in the vault with its note count, or null if the vault
     *  can't be read. Skips dot folders. */
    suspend fun folderTree(vaultId: String): FolderNode?

    /** What [folderTree] last found, to show while it looks again. */
    fun cachedFolderTree(vaultId: String): FolderNode? = null

    /** The subfolders and notes directly inside one folder, given again whenever
     *  they change while this is being collected. A null [folderId] means the
     *  vault's top folder. */
    fun observeFolder(vaultId: String, folderId: String? = null): Flow<FolderContents>

    /** What [observeFolder] last found there, to show while it looks again. */
    fun cachedFolder(vaultId: String, folderId: String? = null): FolderContents? = null

    suspend fun getNote(noteId: String): Note?

    /** Emits when collection starts, and again when something in the note's
     *  folder changes, which may or may not be this note. */
    fun noteChanges(noteId: String): Flow<Unit>

    /** The note's raw file text, decoded (BOM stripped, CRLF normalized to LF) for
     *  editing. [saveNoteContent] re-encodes with whatever shape this note's file
     *  actually had. */
    suspend fun readNoteContent(noteId: String): String?

    /** Writes [content] back, byte-preserving: the file's original line-ending
     *  style and BOM (captured by the last [readNoteContent] call for this note)
     *  are restored, not just whatever happens to be convenient.
     *
     *  [replacing] is the text the caller believes the file holds. If the file
     *  holds something else, another app or a sync tool changed it, and that
     *  version is kept in a copy before [content] is written. */
    suspend fun saveNoteContent(noteId: String, content: String, replacing: String): SaveResult

    /** Registers [treeUri] (from the SAF folder picker) as a vault. The caller is
     *  responsible for having already requested the picker; this just persists it. */
    fun addVault(treeUri: Uri): Vault

    /** Creates a note in [folderId], or in the vault's top folder if null,
     *  holding [content]. A name already in use gets a number after it. */
    suspend fun createNote(
        vaultId: String,
        folderId: String? = null,
        title: String = "Untitled",
        content: String = "# $title\n\n",
    ): Note?

    /** The id of the folder at [path] below the vault's top folder, such as
     *  "Projects/Ideas", making whatever part of it isn't there. */
    suspend fun ensureFolder(vaultId: String, path: String): String?

    /** The bytes of the file that [path], written in the note [noteId], leads
     *  to. Null if there is none inside the vault. */
    suspend fun readAttachment(noteId: String, path: String): ByteArray?

    /** Whether there is a folder at [path]. */
    suspend fun hasFolder(vaultId: String, path: String): Boolean

    /** The name of the vault [startVaultId] gives. */
    fun startVaultName(): String?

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

    /** Moves the note's file into [targetFolderId] (null is the vault's top
     *  folder) of the same vault. Like a rename, a moved file can get a new id,
     *  so callers must switch to the id in [MoveResult.Moved]. */
    suspend fun moveNote(vaultId: String, noteId: String, targetFolderId: String?): MoveResult

    /** Creates a folder called [name] inside [parentFolderId] (null is the
     *  vault's top folder). [name] should already have passed
     *  [com.rushi.wrriter.domain.NoteName.checkFolder]. */
    suspend fun createFolder(vaultId: String, parentFolderId: String?, name: String): CreateFolderResult

    /** The note called [title] (ignoring case) anywhere in the vault, or null.
     *  The one nearest the top folder wins if there are several. */
    suspend fun findNoteByTitle(vaultId: String, title: String): Note?

    /** Notes in the vault with a `[[link]]` to a note called [title], not
     *  counting that note itself. At most [com.rushi.wrriter.domain.NoteSearch.MAX_RESULTS]. */
    suspend fun findLinksTo(vaultId: String, title: String): List<SearchHit>

    /** The tags of every note in the vault that has any, by note id. */
    suspend fun noteTags(vaultId: String): Map<String, List<String>>

    /** What [noteTags] last found, to show while it looks again. */
    fun cachedNoteTags(vaultId: String): Map<String, List<String>>? = null

    /** Renames a tag, and those inside it, in every note. False if a note that
     *  has it couldn't be changed. */
    suspend fun renameTag(vaultId: String, from: String, to: String): Boolean

    /** Takes a tag off every note. Words typed with it stay, without the "#". */
    suspend fun deleteTag(vaultId: String, tag: String): Boolean

    /** Permanently deletes the note's file; there is no trash to restore it
     *  from. Returns false if it couldn't be deleted. */
    suspend fun deleteNote(noteId: String): Boolean
}

sealed interface SaveResult {
    data object Saved : SaveResult

    /** Saved, and what was in the file is now in the note called [copyName]. */
    data class SavedKeepingCopy(val copyName: String) : SaveResult

    /** Nothing that was in the file has been replaced without a copy of it. */
    data object Failed : SaveResult
}

sealed interface RenameResult {
    /** [note] is the renamed note; its id may differ from the old one. */
    data class Renamed(val note: Note) : RenameResult

    /** Another note in the same folder already has that name. */
    data object NameTaken : RenameResult

    data object Failed : RenameResult
}

sealed interface MoveResult {
    /** [note] is the moved note; its id may differ from the old one. */
    data class Moved(val note: Note) : MoveResult

    /** A note with the same name is already in that folder. */
    data object NameTaken : MoveResult

    data object Failed : MoveResult
}

sealed interface CreateFolderResult {
    data class Created(val folder: Folder) : CreateFolderResult

    /** Something in that folder already has that name. */
    data object NameTaken : CreateFolderResult

    data object Failed : CreateFolderResult
}
