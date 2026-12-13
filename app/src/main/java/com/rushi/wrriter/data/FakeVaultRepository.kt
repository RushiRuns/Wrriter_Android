package com.rushi.wrriter.data

import android.net.Uri
import com.rushi.wrriter.domain.FolderContents
import com.rushi.wrriter.domain.FolderNode
import com.rushi.wrriter.domain.Folder
import com.rushi.wrriter.domain.Note
import com.rushi.wrriter.domain.Place
import com.rushi.wrriter.domain.NoteSearch
import com.rushi.wrriter.domain.NoteTags
import com.rushi.wrriter.domain.SearchHit
import com.rushi.wrriter.domain.SearchResults
import com.rushi.wrriter.domain.WikiLinks
import com.rushi.wrriter.domain.Vault
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory stand-in for previews and tests. [SafVaultRepository] is what
 * MainActivity actually uses; nothing outside a preview/test should depend on
 * this directly, only on [VaultRepository].
 */
class FakeVaultRepository : VaultRepository {
    private val vaults = MutableStateFlow(
        listOf(Vault(id = "personal", name = "Personal", uri = "content://fake/personal"))
    )

    private val notes = MutableStateFlow(
        listOf(
            Note(id = "1", vaultId = "personal", title = "Welcome to Wrriter", preview = "This is a sample note.", updatedAt = Instant.now()),
            Note(id = "2", vaultId = "personal", title = "Design tokens", preview = "Colors, type and spacing.", updatedAt = Instant.now()),
        )
    )

    private val contents = mutableMapOf(
        "1" to "This is a sample note until the real vault reader is wired up.",
        "2" to "Colors, type and spacing are ported from the desktop app's tokens.css.",
    )

    override fun observeVaults(): StateFlow<List<Vault>> = vaults

    override fun startVaultId(): String? = vaults.value.firstOrNull()?.id

    override fun rememberVault(vaultId: String) = Unit

    private val places = mutableMapOf<String, Place>()

    override fun lastPlace(vaultId: String): Place = places[vaultId] ?: Place()

    override fun rememberPlace(vaultId: String, place: Place) {
        places[vaultId] = place
    }

    override suspend fun placeStillThere(place: Place): Place = place

    override suspend fun isPinned(vaultId: String, noteId: String): Boolean =
        notes.value.any { it.id == noteId && it.pinned }

    override suspend fun setPinned(vaultId: String, noteId: String, pinned: Boolean): Boolean {
        notes.update { all -> all.map { if (it.id == noteId) it.copy(pinned = pinned) else it } }
        return true
    }

    override suspend fun ensureVaultMarker(vaultId: String): String = vaultId

    override suspend fun folderTree(vaultId: String): FolderNode =
        FolderNode(id = null, name = "Personal", noteCount = notes.value.count { it.vaultId == vaultId }, children = emptyList())

    // The fake has no subfolders: every note sits in the top folder.
    override fun observeFolder(vaultId: String, folderId: String?): Flow<FolderContents> = MutableStateFlow(
        FolderContents(
            name = "Personal",
            folders = emptyList(),
            notes = notes.value.filter { it.vaultId == vaultId },
        )
    )

    override suspend fun getNote(noteId: String): Note? = notes.value.find { it.id == noteId }

    override fun noteChanges(noteId: String): Flow<Unit> = emptyFlow()

    override suspend fun readNoteContent(noteId: String): String? = contents[noteId]

    override suspend fun saveNoteContent(noteId: String, content: String, replacing: String): SaveResult {
        if (!contents.containsKey(noteId)) return SaveResult.Failed
        contents[noteId] = content
        return SaveResult.Saved
    }

    override fun addVault(treeUri: Uri): Vault {
        val vault = Vault(id = UUID.randomUUID().toString(), name = treeUri.lastPathSegment ?: "Vault", uri = treeUri.toString())
        vaults.update { it + vault }
        return vault
    }

    override suspend fun ensureFolder(vaultId: String, path: String): String = path

    override suspend fun hasFolder(vaultId: String, path: String): Boolean = true

    override suspend fun readAttachment(noteId: String, path: String): ByteArray? = null

    override fun startVaultName(): String? = vaults.value.firstOrNull()?.name

    override suspend fun createNote(vaultId: String, folderId: String?, title: String, content: String): Note {
        val id = UUID.randomUUID().toString()
        val note = Note(id = id, vaultId = vaultId, title = title, preview = "", updatedAt = Instant.now())
        contents[id] = ""
        notes.update { it + note }
        return note
    }

    override fun searchNotes(vaultId: String, query: String): Flow<SearchResults> {
        val words = NoteSearch.words(query)
        val hits = notes.value.filter { it.vaultId == vaultId }.mapNotNull { note ->
            val match = NoteSearch.match(note.title, contents[note.id].orEmpty(), words) ?: return@mapNotNull null
            SearchHit(note.copy(preview = match.snippet), folderPath = "", snippet = match.snippet, inTitle = match.inTitle)
        }
        return MutableStateFlow(SearchResults(hits, finished = true))
    }

    override suspend fun moveNote(vaultId: String, noteId: String, targetFolderId: String?): MoveResult =
        notes.value.find { it.id == noteId }?.let { MoveResult.Moved(it) } ?: MoveResult.Failed

    override suspend fun createFolder(vaultId: String, parentFolderId: String?, name: String): CreateFolderResult =
        CreateFolderResult.Created(Folder(id = "$vaultId/$name", name = name))

    override suspend fun findNoteByTitle(vaultId: String, title: String): Note? =
        notes.value.firstOrNull { it.vaultId == vaultId && it.title.equals(title, ignoreCase = true) }

    override suspend fun findLinksTo(vaultId: String, title: String): List<SearchHit> =
        notes.value.filter { it.vaultId == vaultId && !it.title.equals(title, ignoreCase = true) }.mapNotNull { note ->
            val line = WikiLinks.firstLinkTo(contents[note.id].orEmpty(), title) ?: return@mapNotNull null
            SearchHit(note.copy(preview = line), folderPath = "", snippet = line, inTitle = false)
        }

    override suspend fun noteTags(vaultId: String): Map<String, List<String>> = notes.value
        .filter { it.vaultId == vaultId }
        .associate { it.id to NoteTags.of(contents[it.id].orEmpty()) }
        .filterValues { it.isNotEmpty() }

    override suspend fun renameTag(vaultId: String, from: String, to: String): Boolean {
        contents.keys.toList().forEach { contents[it] = NoteTags.rename(contents.getValue(it), from, to) }
        return true
    }

    override suspend fun deleteTag(vaultId: String, tag: String): Boolean {
        contents.keys.toList().forEach { contents[it] = NoteTags.delete(contents.getValue(it), tag) }
        return true
    }

    override suspend fun deleteNote(noteId: String): Boolean {
        val existed = notes.value.any { it.id == noteId }
        notes.update { list -> list.filterNot { it.id == noteId } }
        contents.remove(noteId)
        return existed
    }

    override suspend fun renameNote(noteId: String, newTitle: String): RenameResult {
        val note = notes.value.find { it.id == noteId } ?: return RenameResult.Failed
        if (notes.value.any { it.id != noteId && it.title.equals(newTitle, ignoreCase = true) }) {
            return RenameResult.NameTaken
        }
        val renamed = note.copy(title = newTitle)
        notes.update { list -> list.map { if (it.id == noteId) renamed else it } }
        return RenameResult.Renamed(renamed)
    }
}
