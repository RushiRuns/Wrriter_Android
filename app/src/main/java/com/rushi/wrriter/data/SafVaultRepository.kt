package com.rushi.wrriter.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.rushi.wrriter.domain.Folder
import com.rushi.wrriter.domain.FolderContents
import com.rushi.wrriter.domain.Note
import com.rushi.wrriter.domain.NoteSearch
import com.rushi.wrriter.domain.SearchHit
import com.rushi.wrriter.domain.SearchResults
import com.rushi.wrriter.domain.WikiLinks
import com.rushi.wrriter.domain.Vault
import com.rushi.wrriter.domain.markdown.DecodedText
import com.rushi.wrriter.domain.markdown.LineEnding
import com.rushi.wrriter.domain.markdown.TextCodec
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Reads and writes a vault's .md files through the Storage Access Framework.
 * Scanning a folder and opening a file are both blocking I/O, so every real
 * disk access here runs on Dispatchers.IO.
 *
 * Listing rebuilds a folder's contents from disk on every call instead of
 * watching for changes; the SQLite search index (milestone 5) replaces this
 * with something that doesn't re-read every file's content just to show a
 * preview line.
 */
class SafVaultRepository(private val context: Context) : VaultRepository {
    private val store = VaultStore(context)
    private val vaults = MutableStateFlow(store.loadVaults())

    // How each note's bytes were shaped on disk (BOM, line endings), keyed by
    // noteId, so a save can restore the same shape instead of guessing. Filled
    // in by readNoteContent; a save with no prior read falls back to plain
    // LF/no-BOM, which is the common case for a note this app itself created.
    private val decodedCache = mutableMapOf<String, DecodedText>()

    override fun observeVaults(): Flow<List<Vault>> = vaults

    override fun observeFolder(vaultId: String, folderId: String?): Flow<FolderContents> = flow {
        emit(listFolder(vaultId, folderId))
    }.flowOn(Dispatchers.IO)

    override suspend fun getNote(noteId: String): Note? = withContext(Dispatchers.IO) {
        val file = DocumentFile.fromSingleUri(context, Uri.parse(noteId)) ?: return@withContext null
        if (!file.exists()) return@withContext null
        toNote(file, vaultId = "", withPreview = false)
    }

    override suspend fun readNoteContent(noteId: String): String? = fileLock.withLock {
        withContext(Dispatchers.IO) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(Uri.parse(noteId))?.use { it.readBytes() }
            }.getOrNull() ?: return@withContext null
            val decoded = TextCodec.decode(bytes)
            decodedCache[noteId] = decoded
            decoded.content
        }
    }

    override suspend fun saveNoteContent(noteId: String, content: String): Boolean = fileLock.withLock {
        withContext(Dispatchers.IO) {
            val shape = decodedCache[noteId] ?: DecodedText(content = content, hadBom = false, lineEnding = LineEnding.LF)
            val bytes = TextCodec.encode(content, shape.hadBom, shape.lineEnding)
            val wrote = runCatching {
                // No stream means nothing was written, so that is a failure too.
                checkNotNull(context.contentResolver.openOutputStream(Uri.parse(noteId), "wt"))
                    .use { it.write(bytes) }
            }.isSuccess
            if (wrote) decodedCache[noteId] = shape.copy(content = content)
            wrote
        }
    }

    override fun addVault(treeUri: Uri): Vault {
        context.contentResolver.takePersistableUriPermission(
            treeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        val name = DocumentFile.fromTreeUri(context, treeUri)?.name ?: treeUri.lastPathSegment ?: "Vault"
        val vault = Vault(id = UUID.randomUUID().toString(), name = name, uri = treeUri.toString())
        store.saveVault(vault)
        vaults.update { it + vault }
        return vault
    }

    override suspend fun createNote(vaultId: String, folderId: String?, title: String): Note? = withContext(Dispatchers.IO) {
        val folder = openFolder(vaultId, folderId) ?: return@withContext null
        val safeTitle = title.ifBlank { "Untitled" }
        val file = folder.createFile("text/markdown", "$safeTitle.md") ?: return@withContext null
        val initialContent = "# $safeTitle\n\n"
        context.contentResolver.openOutputStream(file.uri, "wt")?.use {
            it.write(initialContent.toByteArray(Charsets.UTF_8))
        }
        decodedCache[file.uri.toString()] = DecodedText(content = initialContent, hadBom = false, lineEnding = LineEnding.LF)
        toNote(file, vaultId, withPreview = false)
    }

    override suspend fun renameNote(noteId: String, newTitle: String): RenameResult = fileLock.withLock {
        withContext(Dispatchers.IO) {
            val uri = Uri.parse(noteId)
            val file = DocumentFile.fromSingleUri(context, uri)
            if (file == null || !file.exists()) return@withContext RenameResult.Failed

            val newName = "$newTitle.md"
            if (file.name == newName) return@withContext RenameResult.Renamed(toNote(file, "", withPreview = false))
            if (siblingNames(uri).any { it.equals(newName, ignoreCase = true) && !it.equals(file.name, ignoreCase = true) }) {
                return@withContext RenameResult.NameTaken
            }

            val newUri = runCatching { DocumentsContract.renameDocument(context.contentResolver, uri, newName) }.getOrNull()
                ?: return@withContext RenameResult.Failed
            val renamed = DocumentFile.fromSingleUri(context, newUri)
            if (renamed == null || !renamed.exists()) return@withContext RenameResult.Failed

            // Keep how the file's bytes were shaped, under its new id.
            decodedCache.remove(noteId)?.let { decodedCache[newUri.toString()] = it }
            RenameResult.Renamed(toNote(renamed, "", withPreview = false))
        }
    }

    override fun searchNotes(vaultId: String, query: String): Flow<SearchResults> = flow {
        val words = NoteSearch.words(query)
        val root = openFolder(vaultId, null)
        if (words.isEmpty() || root == null) {
            emit(SearchResults(emptyList(), finished = true))
            return@flow
        }

        // Walks every folder, reading each note once, and shows what it has
        // found after each match. Results are ranked as they grow: notes whose
        // name has every word first, then the most recently changed.
        val hits = mutableListOf<SearchHit>()
        fun ranked() = hits.sortedWith(compareByDescending<SearchHit> { it.inTitle }.thenByDescending { it.note.updatedAt })
        val folders = ArrayDeque<Pair<DocumentFile, String>>()
        folders.add(root to "")
        while (folders.isNotEmpty()) {
            val (folder, path) = folders.removeFirst()
            for (file in folder.listFiles()) {
                currentCoroutineContext().ensureActive()
                val name = file.name ?: continue
                if (file.isDirectory) {
                    // Dot folders (.obsidian, .trash, .git) hold app data, not notes.
                    if (!name.startsWith(".")) folders.add(file to if (path.isEmpty()) name else "$path / $name")
                    continue
                }
                if (!name.endsWith(".md") || !file.isFile) continue

                // A huge file is matched by name only rather than read whole.
                val content = if (file.length() > MAX_SEARCHED_FILE_BYTES) "" else readForSearch(file.uri)
                val match = NoteSearch.match(name.removeSuffix(".md"), content, words) ?: continue
                val note = toNote(file, vaultId, withPreview = false).copy(preview = match.snippet)
                hits += SearchHit(note, folderPath = path, snippet = match.snippet, inTitle = match.inTitle)
                if (hits.size >= NoteSearch.MAX_RESULTS) {
                    emit(SearchResults(ranked(), finished = true, limited = true))
                    return@flow
                }
                emit(SearchResults(ranked(), finished = false))
            }
        }
        emit(SearchResults(ranked(), finished = true))
    }.flowOn(Dispatchers.IO)

    private suspend fun readForSearch(uri: Uri): String = fileLock.withLock {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return@withLock ""
        TextCodec.decode(bytes).content
    }

    override suspend fun moveNote(vaultId: String, noteId: String, targetFolderId: String?): MoveResult = fileLock.withLock {
        withContext(Dispatchers.IO) {
            val uri = Uri.parse(noteId)
            val file = DocumentFile.fromSingleUri(context, uri)
            val target = openFolder(vaultId, targetFolderId)
            if (file == null || !file.exists() || target == null || !target.isDirectory) return@withContext MoveResult.Failed

            val sourceParentId = parentDocumentId(uri) ?: return@withContext MoveResult.Failed
            val targetId = runCatching { DocumentsContract.getDocumentId(target.uri) }.getOrNull()
                ?: return@withContext MoveResult.Failed
            // Dropping a note back where it already is changes nothing.
            if (sourceParentId == targetId) return@withContext MoveResult.Moved(toNote(file, vaultId, withPreview = false))

            val name = file.name.orEmpty()
            if (target.listFiles().any { it.name.equals(name, ignoreCase = true) }) return@withContext MoveResult.NameTaken

            val sourceParentUri = runCatching { DocumentsContract.buildDocumentUriUsingTree(uri, sourceParentId) }.getOrNull()
                ?: return@withContext MoveResult.Failed
            val newUri = runCatching {
                DocumentsContract.moveDocument(context.contentResolver, uri, sourceParentUri, target.uri)
            }.getOrNull() ?: return@withContext MoveResult.Failed
            val moved = DocumentFile.fromSingleUri(context, newUri)
            if (moved == null || !moved.exists()) return@withContext MoveResult.Failed

            decodedCache.remove(noteId)?.let { decodedCache[newUri.toString()] = it }
            MoveResult.Moved(toNote(moved, vaultId, withPreview = false))
        }
    }

    override suspend fun createFolder(vaultId: String, parentFolderId: String?, name: String): CreateFolderResult =
        withContext(Dispatchers.IO) {
            val parent = openFolder(vaultId, parentFolderId) ?: return@withContext CreateFolderResult.Failed
            if (parent.listFiles().any { it.name.equals(name, ignoreCase = true) }) return@withContext CreateFolderResult.NameTaken
            val created = runCatching { parent.createDirectory(name) }.getOrNull()
                ?: return@withContext CreateFolderResult.Failed
            CreateFolderResult.Created(Folder(id = created.uri.toString(), name = created.name.orEmpty()))
        }

    override suspend fun findNoteByTitle(vaultId: String, title: String): Note? = withContext(Dispatchers.IO) {
        var found: Note? = null
        scanNotes(vaultId) { file, _ ->
            if (file.name.orEmpty().removeSuffix(".md").equals(title, ignoreCase = true)) {
                found = toNote(file, vaultId, withPreview = false)
                false
            } else {
                true
            }
        }
        found
    }

    override suspend fun findLinksTo(vaultId: String, title: String): List<SearchHit> = withContext(Dispatchers.IO) {
        val hits = mutableListOf<SearchHit>()
        scanNotes(vaultId) { file, path ->
            val ownTitle = file.name.orEmpty().removeSuffix(".md")
            if (!ownTitle.equals(title, ignoreCase = true) && file.length() <= MAX_SEARCHED_FILE_BYTES) {
                val line = WikiLinks.firstLinkTo(readForSearch(file.uri), title)
                if (line != null) {
                    hits += SearchHit(toNote(file, vaultId, withPreview = false).copy(preview = line), path, line, inTitle = false)
                }
            }
            hits.size < NoteSearch.MAX_RESULTS
        }
        hits.sortedByDescending { it.note.updatedAt }
    }

    /** Visits every note in the vault, nearest the top folder first, with the
     *  folder path it is in. [visit] returns false to stop. Skips dot folders. */
    private suspend fun scanNotes(vaultId: String, visit: suspend (DocumentFile, String) -> Boolean) {
        val root = openFolder(vaultId, null) ?: return
        val folders = ArrayDeque<Pair<DocumentFile, String>>()
        folders.add(root to "")
        while (folders.isNotEmpty()) {
            val (folder, path) = folders.removeFirst()
            for (file in folder.listFiles()) {
                currentCoroutineContext().ensureActive()
                val name = file.name ?: continue
                if (file.isDirectory) {
                    if (!name.startsWith(".")) folders.add(file to if (path.isEmpty()) name else "$path / $name")
                } else if (name.endsWith(".md") && file.isFile) {
                    if (!visit(file, path)) return
                }
            }
        }
    }

    /** The document id of the folder that holds the document at [uri], from its
     *  path-style id ("primary:Documents/Vault/a.md"); null where ids aren't paths. */
    private fun parentDocumentId(uri: Uri): String? {
        val id = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
        return id.substringBeforeLast('/', missingDelimiterValue = "").ifEmpty { null }
    }

    override suspend fun deleteNote(noteId: String): Boolean = fileLock.withLock {
        withContext(Dispatchers.IO) {
            val file = DocumentFile.fromSingleUri(context, Uri.parse(noteId))
            val deleted = file != null && file.exists() && runCatching { file.delete() }.getOrDefault(false)
            if (deleted) decodedCache.remove(noteId)
            deleted
        }
    }

    /** The file names in the same folder as the document at [noteUri]. A
     *  document URI doesn't point at its folder, so this finds it from the
     *  document's path-style id ("primary:Documents/Vault/a.md"). Where ids
     *  aren't paths it finds nothing, and the rename itself has the last word. */
    private fun siblingNames(noteUri: Uri): List<String> {
        val id = runCatching { DocumentsContract.getDocumentId(noteUri) }.getOrNull() ?: return emptyList()
        val parentId = id.substringBeforeLast('/', missingDelimiterValue = "")
        if (parentId.isEmpty()) return emptyList()
        val parentUri = runCatching { DocumentsContract.buildDocumentUriUsingTree(noteUri, parentId) }.getOrNull()
            ?: return emptyList()
        val parent = DocumentFile.fromTreeUri(context, parentUri) ?: return emptyList()
        return runCatching { parent.listFiles().mapNotNull { it.name } }.getOrDefault(emptyList())
    }

    private fun openFolder(vaultId: String, folderId: String?): DocumentFile? {
        val vault = vaults.value.find { it.id == vaultId } ?: return null
        // A subfolder's id is a document URI inside the vault's tree, which
        // fromTreeUri resolves to that folder rather than the top one.
        return DocumentFile.fromTreeUri(context, Uri.parse(folderId ?: vault.uri))
    }

    private fun listFolder(vaultId: String, folderId: String?): FolderContents {
        val folder = openFolder(vaultId, folderId)
            ?: return FolderContents(name = "", folders = emptyList(), notes = emptyList())
        val (directories, files) = folder.listFiles().partition { it.isDirectory }
        return FolderContents(
            name = folder.name.orEmpty(),
            folders = directories
                .map { Folder(id = it.uri.toString(), name = it.name.orEmpty()) }
                // Dot folders (.obsidian, .trash, .git) hold app data, not notes.
                .filterNot { it.name.startsWith(".") }
                .sortedBy { it.name.lowercase() },
            notes = files
                .filter { it.isFile && it.name?.endsWith(".md") == true }
                .map { toNote(it, vaultId, withPreview = true) }
                .sortedByDescending { it.updatedAt },
        )
    }

    private fun toNote(file: DocumentFile, vaultId: String, withPreview: Boolean): Note {
        val preview = if (withPreview) readPreview(file.uri) else ""
        return Note(
            id = file.uri.toString(),
            vaultId = vaultId,
            title = file.name.orEmpty().removeSuffix(".md").ifBlank { "Untitled" },
            preview = preview,
            updatedAt = Instant.ofEpochMilli(file.lastModified()),
        )
    }

    private fun readPreview(uri: Uri): String {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return ""
        val text = TextCodec.decode(bytes).content
        return text.lineSequence()
            .map { it.trim().trimStart('#').trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
    }

    private companion object {
        // Shared by every instance: a recreated activity gets a new repository,
        // and its read must not catch the old one's last save half-written.
        val fileLock = Mutex()

        const val MAX_SEARCHED_FILE_BYTES = 5L * 1024 * 1024
    }
}
