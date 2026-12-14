package com.rushi.wrriter.data

import kotlinx.coroutines.NonCancellable
import com.rushi.wrriter.domain.NoteLinks
import com.rushi.wrriter.domain.LinkRename
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.rushi.wrriter.domain.Attachments
import com.rushi.wrriter.domain.Folder
import com.rushi.wrriter.domain.FolderContents
import com.rushi.wrriter.domain.FolderNode
import com.rushi.wrriter.domain.Note
import com.rushi.wrriter.domain.NoteListText
import com.rushi.wrriter.domain.NoteSearch
import com.rushi.wrriter.domain.NoteTags
import com.rushi.wrriter.domain.InlineTags
import com.rushi.wrriter.domain.OutsideChange
import com.rushi.wrriter.domain.Pins
import com.rushi.wrriter.domain.Place
import com.rushi.wrriter.domain.SearchHit
import com.rushi.wrriter.domain.SearchResults
import com.rushi.wrriter.domain.WikiLinks
import com.rushi.wrriter.domain.Vault
import com.rushi.wrriter.domain.VaultMarker
import com.rushi.wrriter.domain.markdown.DecodedText
import com.rushi.wrriter.domain.markdown.LineEnding
import com.rushi.wrriter.domain.markdown.TextCodec
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.transform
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

    // Saves not yet known to be whole. Kept out of backups: an entry only means
    // something on the phone that made it.
    private val journal = SaveJournal(File(context.noBackupFilesDir, "pending-saves"))

    override fun observeVaults(): Flow<List<Vault>> = vaults

    override fun startVaultId(): String? {
        val last = store.loadLastVaultId()
        return (vaults.value.find { it.id == last } ?: vaults.value.firstOrNull())?.id
    }

    override fun rememberVault(vaultId: String) = store.saveLastVaultId(vaultId)

    override fun lastPlace(vaultId: String): Place = store.loadPlace(vaultId)

    override fun rememberPlace(vaultId: String, place: Place) = store.savePlace(vaultId, place)

    override suspend fun placeStillThere(place: Place): Place = withContext(Dispatchers.IO) {
        fun at(id: String) = runCatching {
            DocumentFile.fromSingleUri(context, Uri.parse(id))?.takeIf { it.exists() }
        }.getOrNull()
        Place(
            folderId = place.folderId?.takeIf { at(it)?.isDirectory == true },
            noteId = place.noteId?.takeIf { at(it)?.isFile == true },
        )
    }

    override suspend fun isPinned(vaultId: String, noteId: String): Boolean = withContext(Dispatchers.IO) {
        val path = pinPath(noteId) ?: return@withContext false
        path in readPins(vaultId).orEmpty()
    }

    override suspend fun setPinned(vaultId: String, noteId: String, pinned: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            val path = pinPath(noteId) ?: return@withContext false
            changePins(vaultId) { Pins.with(it, path, pinned) }
        }

    /** The note's path below its vault's top folder, which is what pins go by.
     *  Null where storage ids aren't paths. */
    private fun pinPath(noteId: String): String? = runCatching {
        val uri = Uri.parse(noteId)
        Pins.pathIn(DocumentsContract.getTreeDocumentId(uri), DocumentsContract.getDocumentId(uri))
    }.getOrNull()

    /** The vault's `.wrriter` folder, or null if it has none yet. */
    private fun dataFolder(vaultId: String): Child? {
        val top = folderChildrenUri(vaultId, null) ?: return null
        return runCatching {
            children(top).firstOrNull { it.isFolder && it.name.equals(VaultMarker.FOLDER, ignoreCase = true) }
        }.getOrNull()
    }

    private fun childrenOf(folder: Child): Uri =
        DocumentsContract.buildChildDocumentsUriUsingTree(folder.uri, DocumentsContract.getDocumentId(folder.uri))

    /** The pinned paths, or null if the file is there but can't be made out. */
    private fun readPins(vaultId: String): List<String>? = runCatching {
        val folder = dataFolder(vaultId) ?: return emptyList()
        val file = children(childrenOf(folder)).firstOrNull { it.name.equals(Pins.FILE, ignoreCase = true) }
            ?: return emptyList()
        readBytes(file.uri)?.let { Pins.parse(it.toString(Charsets.UTF_8)) }
    }.getOrNull()

    /** Reads, changes and writes back the pins, one change at a time. A file that
     *  can't be read is left as it is. */
    private fun changePins(vaultId: String, change: (List<String>) -> List<String>): Boolean = synchronized(pinsLock) {
        runCatching {
            val before = readPins(vaultId) ?: return false
            val after = change(before)
            if (after == before) return true
            val root = openFolder(vaultId, null) ?: return false
            val folder = root.child(VaultMarker.FOLDER) ?: root.createDirectory(VaultMarker.FOLDER) ?: return false
            val file = folder.child(Pins.FILE) ?: folder.createFile("application/json", Pins.FILE) ?: return false
            writeBytes(file.uri, Pins.content(after).toByteArray(Charsets.UTF_8))
        }.getOrDefault(false)
    }

    /** Takes a note's pin along to [newId], or drops it if the note was deleted. */
    private fun movePin(oldId: String, newId: String?) {
        val vault = vaultOf(Uri.parse(oldId)) ?: return
        val from = pinPath(oldId) ?: return
        val to = newId?.let { pinPath(it) ?: return }
        changePins(vault.id) { Pins.moved(it, from, to) }
    }

    /** The vault the document at [uri] was opened through. */
    private fun vaultOf(uri: Uri): Vault? = runCatching {
        val tree = DocumentsContract.getTreeDocumentId(uri)
        vaults.value.find {
            val vault = Uri.parse(it.uri)
            vault.authority == uri.authority && DocumentsContract.getTreeDocumentId(vault) == tree
        }
    }.getOrNull()

    override suspend fun ensureVaultMarker(vaultId: String): String? = withContext(Dispatchers.IO) {
        val vault = vaults.value.find { it.id == vaultId } ?: return@withContext null
        ensureMarker(vault, isNew = false)
    }

    /** [isNew] is true as the vault is added, which is when a copy of a vault
     *  already here is told apart from it. */
    private fun ensureMarker(vault: Vault, isNew: Boolean): String? = synchronized(markerLock) {
        runCatching {
            val root = DocumentFile.fromTreeUri(context, Uri.parse(vault.uri)) ?: return null
            val existing = readMarker(root)
            val folder = treeDocumentId(vault) ?: return null
            val others = vaults.value.filter { it.id != vault.id && treeDocumentId(it) != folder }
            if (existing != null) {
                // A copied folder carries the original's id, and is its own vault.
                val isCopy = isNew && others.any { other ->
                    DocumentFile.fromTreeUri(context, Uri.parse(other.uri))?.let(::readMarker) == existing
                }
                return if (isCopy) writeMarker(root) else existing
            }
            val isNested = others.any { other ->
                treeDocumentId(other)?.let { VaultMarker.isInside(folder, it) } == true
            } || holdsAMarker(root)
            if (isNested) null else writeMarker(root)
        }.getOrNull()
    }

    private fun treeDocumentId(vault: Vault): String? =
        runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(vault.uri)) }.getOrNull()

    private fun DocumentFile.child(name: String): DocumentFile? =
        listFiles().firstOrNull { it.name.equals(name, ignoreCase = true) }

    /** Null if there is no id there. Throws if the file is there but can't be
     *  read, so that it isn't written over with a new id. */
    private fun readMarker(folder: DocumentFile): String? {
        val file = folder.child(VaultMarker.FOLDER)?.child(VaultMarker.FILE) ?: return null
        val bytes = checkNotNull(readBytes(file.uri))
        return VaultMarker.idIn(bytes.toString(Charsets.UTF_8))
    }

    private fun writeMarker(root: DocumentFile): String? {
        val folder = root.child(VaultMarker.FOLDER) ?: root.createDirectory(VaultMarker.FOLDER) ?: return null
        // A provider may change a name it doesn't like; that would be no marker.
        if (!folder.isDirectory || !folder.name.equals(VaultMarker.FOLDER, ignoreCase = true)) return null
        val file = folder.child(VaultMarker.FILE)
            ?: folder.createFile("application/json", VaultMarker.FILE)
            ?: return null
        val id = UUID.randomUUID().toString()
        return id.takeIf { writeBytes(file.uri, VaultMarker.content(id).toByteArray(Charsets.UTF_8)) }
    }

    /** Whether a folder below [root] is a vault already, looked for as far as the
     *  desktop app looks. */
    private fun holdsAMarker(root: DocumentFile): Boolean {
        var level = listOf(root)
        var looked = 0
        repeat(MARKER_SCAN_DEPTH) {
            level = level.flatMap { folder ->
                folder.listFiles().filter { child ->
                    val name = child.name.orEmpty()
                    child.isDirectory && !name.startsWith(".") && !name.equals("attachments", ignoreCase = true)
                }
            }
            for (folder in level) {
                if (++looked > MARKER_SCAN_MAX_FOLDERS) return false
                if (folder.child(VaultMarker.FOLDER)?.child(VaultMarker.FILE) != null) return true
            }
        }
        return false
    }

    override suspend fun folderTree(vaultId: String): FolderNode? = withContext(Dispatchers.IO) {
        val vault = vaults.value.find { it.id == vaultId } ?: return@withContext null
        runCatching {
            val tree = Uri.parse(vault.uri)
            readFolder(tree, DocumentsContract.getTreeDocumentId(tree), id = null, name = vault.name)
        }.getOrNull()?.also { treeCache[vaultId] = it }
    }

    override fun cachedFolderTree(vaultId: String): FolderNode? = treeCache[vaultId]

    // One query per folder. Going through DocumentFile would ask again for
    // every file's name and type, which is too slow for a whole vault.
    private suspend fun readFolder(tree: Uri, documentId: String, id: String?, name: String): FolderNode {
        currentCoroutineContext().ensureActive()
        val folders = mutableListOf<Pair<String, String>>()
        var notes = 0
        context.contentResolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId),
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val childName = cursor.getString(1) ?: continue
                if (cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (!childName.startsWith(".")) folders += cursor.getString(0) to childName
                } else if (childName.endsWith(".md")) {
                    notes++
                }
            }
        }
        val children = folders.sortedBy { it.second.lowercase() }.map { (childId, childName) ->
            // The same id listFolder gives this folder.
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, childId).toString()
            readFolder(tree, childId, uri, childName)
        }
        return FolderNode(id = id, name = name, noteCount = notes, children = children)
    }

    override fun observeFolder(vaultId: String, folderId: String?): Flow<FolderContents> = flow {
        // Before anything is shown, so no note is listed cut short.
        fileLock.withLock { journal.all().forEach(::finishSave) }
        emitAll(
            watched(vaultId, folderId).transform {
                emitFolder(vaultId, folderId)
                // A sync can touch many files in a row; take them together.
                delay(SETTLE_MS)
            },
        )
    }.flowOn(Dispatchers.IO)

    /** Changes to what [observeFolder] lists: for "Notes", in any folder. */
    private fun watched(vaultId: String, folderId: String?): Flow<Unit> {
        // A pin made on another device arrives as a change to a file in here.
        val pins = flow {
            val folder = dataFolder(vaultId) ?: return@flow
            // Its first emission says only that the watching has begun.
            emitAll(changesIn(childrenOf(folder)).drop(1))
        }
        return merge(watchedNotes(vaultId, folderId), pins).conflate()
    }

    private fun watchedNotes(vaultId: String, folderId: String?): Flow<Unit> {
        val top = folderChildrenUri(vaultId, folderId)
        if (folderId != null || top == null) return changesIn(top)
        return flow {
            val folders = runCatching { below(children(top)) }.getOrDefault(emptyList())
                .plus(runCatching { children(top) }.getOrDefault(emptyList()))
                .filter { it.isFolder && !it.name.startsWith(".") }
                .map {
                    DocumentsContract.buildChildDocumentsUriUsingTree(it.uri, DocumentsContract.getDocumentId(it.uri))
                }
            emitAll((folders + top).map(::changesIn).merge().conflate())
        }
    }

    override fun cachedFolder(vaultId: String, folderId: String?): FolderContents? =
        folderCache[folderKey(vaultId, folderId)]

    private fun folderKey(vaultId: String, folderId: String?) = "$vaultId\n${folderId.orEmpty()}"

    override fun noteChanges(noteId: String): Flow<Unit> {
        val uri = Uri.parse(noteId)
        val folder = runCatching {
            parentDocumentId(uri)?.let { DocumentsContract.buildChildDocumentsUriUsingTree(uri, it) }
        }.getOrNull()
        return changesIn(folder).transform {
            emit(Unit)
            delay(SETTLE_MS)
        }.flowOn(Dispatchers.IO)
    }

    private fun folderChildrenUri(vaultId: String, folderId: String?): Uri? {
        val vault = vaults.value.find { it.id == vaultId } ?: return null
        return runCatching {
            val uri = Uri.parse(folderId ?: vault.uri)
            val documentId = if (folderId == null) {
                DocumentsContract.getTreeDocumentId(uri)
            } else {
                DocumentsContract.getDocumentId(uri)
            }
            DocumentsContract.buildChildDocumentsUriUsingTree(uri, documentId)
        }.getOrNull()
    }

    /** Emits at once, then whenever something directly inside the folder listed
     *  by [childrenUri] is added, removed, renamed or written. */
    private fun changesIn(childrenUri: Uri?): Flow<Unit> = callbackFlow {
        // The storage provider only watches a folder while a query on it is open.
        val cursor = childrenUri?.let { uri ->
            runCatching {
                context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
            }.getOrNull()
        }
        cursor?.registerContentObserver(object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        })
        trySend(Unit)
        awaitClose { cursor?.close() }
    }.conflate()

    override suspend fun getNote(noteId: String): Note? = withContext(Dispatchers.IO) {
        // One query for both: a DocumentFile asks once for each, which shows
        // as a wait when a note opens.
        runCatching {
            context.contentResolver.query(
                Uri.parse(noteId),
                arrayOf(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                Note(
                    id = noteId,
                    vaultId = "",
                    title = titleOf(cursor.getString(0).orEmpty()),
                    preview = "",
                    updatedAt = Instant.ofEpochMilli(cursor.getLong(1)),
                )
            }
        }.getOrNull()
    }

    override suspend fun readNoteContent(noteId: String): String? = fileLock.withLock {
        withContext(Dispatchers.IO) {
            journal.get(noteId)?.let(::finishSave)
            val bytes = readBytes(Uri.parse(noteId)) ?: return@withContext null
            val decoded = TextCodec.decode(bytes)
            decodedCache[noteId] = decoded
            decoded.content
        }
    }

    override suspend fun saveNoteContent(noteId: String, content: String, replacing: String): SaveResult =
        fileLock.withLock {
            withContext(Dispatchers.IO) {
                val uri = Uri.parse(noteId)
                val shape = decodedCache[noteId] ?: DecodedText(content = content, hadBom = false, lineEnding = LineEnding.LF)
                val bytes = TextCodec.encode(content, shape.hadBom, shape.lineEnding)
                // A file that can't be read can't be checked, so it isn't written over.
                val onDisk = readBytes(uri) ?: return@withContext SaveResult.Failed
                var copyName: String? = null
                if (OutsideChange.wouldBeLost(onDisk, replacing, content, journal.get(noteId)?.intended)) {
                    copyName = keepCopy(uri, onDisk, "External") ?: return@withContext SaveResult.Failed
                }
                // The entry stays until the file is whole, to be finished later
                // if this is cut off or fails.
                if (!journal.put(PendingSave(noteId, intended = bytes, previous = onDisk))) {
                    return@withContext SaveResult.Failed
                }
                if (!writeBytes(uri, bytes)) return@withContext SaveResult.Failed
                journal.remove(noteId)
                decodedCache[noteId] = shape.copy(content = content)
                // The time and size of the file may not show a small change.
                linkCache.remove(noteId)
                if (copyName == null) SaveResult.Saved else SaveResult.SavedKeepingCopy(copyName)
            }
        }

    private fun readBytes(uri: Uri): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    }.getOrNull()

    private fun writeBytes(uri: Uri, bytes: ByteArray): Boolean = runCatching {
        // No descriptor means nothing was written, so that is a failure too.
        val descriptor = checkNotNull(context.contentResolver.openFileDescriptor(uri, "wt"))
        ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { stream ->
            stream.write(bytes)
            // Onto the disk before the save counts. Not every provider can.
            runCatching { stream.fd.sync() }
        }
    }.isSuccess

    /** Deals with a save that was cut off or failed. It stays in the journal if
     *  its text still couldn't be put into the vault. */
    private fun finishSave(save: PendingSave) {
        val uri = Uri.parse(save.noteId)
        val done = when (recoveryFor(readBytes(uri), save)) {
            Recovery.ALREADY_SAVED -> true
            Recovery.FINISH_WRITE -> writeBytes(uri, save.intended)
            Recovery.KEEP_COPY -> keepCopy(uri, save.intended, "Recovered") != null
        }
        if (done) journal.remove(save.noteId)
    }

    /** Puts [bytes] in a new file beside the note at [noteUri], never over one
     *  that is there. Returns the new note's name, or null if it couldn't. */
    private fun keepCopy(noteUri: Uri, bytes: ByteArray, label: String): String? = runCatching {
        val parentId = parentDocumentId(noteUri) ?: return null
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(noteUri, parentId)
        val parent = DocumentFile.fromTreeUri(context, parentUri) ?: return null
        val title = DocumentsContract.getDocumentId(noteUri).substringAfterLast('/').removeSuffix(".md")
        val files = parent.listFiles().associateBy { it.name.orEmpty().lowercase() }
        // The first name that is free, or that an earlier try already used to
        // keep exactly this version.
        val name = generateSequence(1) { it + 1 }
            .map { OutsideChange.copyName(title, it, label) }
            .first { name ->
                val existing = files["$name.md".lowercase()]
                existing == null || readBytes(existing.uri)?.contentEquals(bytes) == true
            }
        if ("$name.md".lowercase() !in files) {
            val copy = parent.createFile("text/markdown", "$name.md") ?: return null
            if (!writeBytes(copy.uri, bytes)) {
                copy.delete()
                return null
            }
        }
        name
    }.getOrNull()

    override fun addVault(treeUri: Uri): Vault {
        context.contentResolver.takePersistableUriPermission(
            treeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        val name = DocumentFile.fromTreeUri(context, treeUri)?.name ?: treeUri.lastPathSegment ?: "Vault"
        val vault = Vault(id = UUID.randomUUID().toString(), name = name, uri = treeUri.toString())
        store.saveVault(vault)
        vaults.update { it + vault }
        ensureMarker(vault, isNew = true)
        return vault
    }

    override suspend fun createNote(vaultId: String, folderId: String?, title: String, content: String): Note? =
        withContext(Dispatchers.IO) {
            val folder = openFolder(vaultId, folderId) ?: return@withContext null
            val safeTitle = title.ifBlank { "Untitled" }
            val file = folder.createFile("text/markdown", "$safeTitle.md") ?: return@withContext null
            if (!writeBytes(file.uri, content.toByteArray(Charsets.UTF_8))) {
                file.delete()
                return@withContext null
            }
            decodedCache[file.uri.toString()] = DecodedText(content = content, hadBom = false, lineEnding = LineEnding.LF)
            toNote(file, vaultId, withPreview = false)
        }

    override suspend fun ensureFolder(vaultId: String, path: String): String? = withContext(Dispatchers.IO) {
        var folder = openFolder(vaultId, null) ?: return@withContext null
        for (name in path.split('/')) {
            val existing = folder.child(name)
            folder = when {
                existing == null -> folder.createDirectory(name) ?: return@withContext null
                existing.isDirectory -> existing
                else -> return@withContext null
            }
        }
        folder.uri.toString()
    }

    override suspend fun readAttachment(noteId: String, path: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val note = Uri.parse(noteId)
            val root = DocumentsContract.getTreeDocumentId(note)
            val id = Attachments.resolve(root, DocumentsContract.getDocumentId(note), path)
                ?: return@runCatching null
            val file = DocumentsContract.buildDocumentUriUsingTree(note, id)
            context.contentResolver.openInputStream(file)?.use { it.readBytes() }
        }.getOrNull()
    }

    override suspend fun hasFolder(vaultId: String, path: String): Boolean = withContext(Dispatchers.IO) {
        var folder = openFolder(vaultId, null) ?: return@withContext false
        for (name in path.split('/')) {
            folder = folder.child(name)?.takeIf { it.isDirectory } ?: return@withContext false
        }
        true
    }

    override fun startVaultName(): String? {
        val id = startVaultId()
        return vaults.value.find { it.id == id }?.name
    }

    override suspend fun renameNote(noteId: String, newTitle: String): RenameResult {
        val oldName = withContext(Dispatchers.IO) { DocumentFile.fromSingleUri(context, Uri.parse(noteId))?.name }
        val result = renameFile(noteId, newTitle)
        if (result is RenameResult.Renamed && oldName != null && oldName != "$newTitle.md") {
            // Carried through even if the screen is left meanwhile.
            withContext(NonCancellable + Dispatchers.IO) {
                movePin(noteId, result.note.id)
                runCatching { updateLinks(result.note.id, titleOf(oldName), newTitle) }
            }
        }
        return result
    }

    /** Points the links in the other notes of the vault at the new name. */
    private suspend fun updateLinks(renamedId: String, oldName: String, newName: String) {
        val vault = vaultOf(Uri.parse(renamedId)) ?: return
        val notes = linkedNotes(vault.id)
        val folder = notes.find { it.id == renamedId }?.path.orEmpty().replace(" / ", "/")
        val shared = notes.any { it.id != renamedId && titleOf(it.name).equals(oldName, ignoreCase = true) }
        for (note in notes) {
            if (note.id == renamedId || !note.links.has(oldName)) continue
            val bytes = readBytes(Uri.parse(note.id)) ?: continue
            val decoded = TextCodec.decode(bytes)
            // Only a file that can be written back as it was, apart from the links.
            if (!TextCodec.encode(decoded.content, decoded.hadBom, decoded.lineEnding).contentEquals(bytes)) continue
            val updated = LinkRename.rewrite(decoded.content, oldName, newName, folder, shared)
            if (updated == decoded.content) continue
            decodedCache[note.id] = decoded
            saveNoteContent(note.id, updated, decoded.content)
        }
    }

    override suspend fun noteTags(vaultId: String): Map<String, List<String>> = withContext(Dispatchers.IO) {
        linkedNotes(vaultId).filter { it.tags.isNotEmpty() }.associate { it.id to it.tags }
            .also { tagsCache[vaultId] = it }
    }

    override fun cachedNoteTags(vaultId: String): Map<String, List<String>>? = tagsCache[vaultId]

    override suspend fun renameTag(vaultId: String, from: String, to: String): Boolean =
        rewriteTagged(vaultId, from) { NoteTags.rename(it, from, to) }

    override suspend fun deleteTag(vaultId: String, tag: String): Boolean =
        rewriteTagged(vaultId, tag) { NoteTags.delete(it, tag) }

    /** Changes every note that has [tag] or a tag inside it. Carried through even
     *  if the screen is left meanwhile. */
    private suspend fun rewriteTagged(vaultId: String, tag: String, change: (String) -> String): Boolean =
        withContext(NonCancellable + Dispatchers.IO) {
            var allChanged = true
            for (note in linkedNotes(vaultId)) {
                if (note.tags.none { InlineTags.isUnder(it, tag) }) continue
                val bytes = readBytes(Uri.parse(note.id))
                val decoded = bytes?.let(TextCodec::decode)
                // Only a file that can be written back as it was, apart from the tags.
                if (decoded == null ||
                    !TextCodec.encode(decoded.content, decoded.hadBom, decoded.lineEnding).contentEquals(bytes)
                ) {
                    allChanged = false
                    continue
                }
                val updated = change(decoded.content)
                if (updated == decoded.content) continue
                decodedCache[note.id] = decoded
                if (saveNoteContent(note.id, updated, decoded.content) == SaveResult.Failed) allChanged = false
            }
            allChanged
        }

    private suspend fun renameFile(noteId: String, newTitle: String): RenameResult = fileLock.withLock {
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
        val pins = readPins(vaultId).orEmpty().toSet()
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
                val note = toNote(file, vaultId, withPreview = false).copy(
                    preview = match.snippet,
                    pinned = pinPath(file.uri.toString()) in pins,
                )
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
            movePin(noteId, newUri.toString())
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
        linkedNotes(vaultId)
            .filter { !titleOf(it.name).equals(title, ignoreCase = true) }
            .mapNotNull { note ->
                val line = note.links.wiki[title.lowercase()] ?: return@mapNotNull null
                val found = Note(
                    id = note.id,
                    vaultId = vaultId,
                    title = titleOf(note.name),
                    preview = line,
                    updatedAt = Instant.ofEpochMilli(note.modified),
                )
                SearchHit(found, note.path, line, inTitle = false)
            }
            .sortedByDescending { it.note.updatedAt }
            .take(NoteSearch.MAX_RESULTS)
    }

    /** A note, the folders it is in ("A / B"), what it links to and its tags. */
    private class LinkedNote(
        val id: String,
        val name: String,
        val path: String,
        val modified: Long,
        val links: NoteLinks,
        val tags: List<String>,
    )

    /** Every note in the vault with its links. Only notes changed since they
     *  were last read are read again, several at once. */
    private suspend fun linkedNotes(vaultId: String): List<LinkedNote> {
        val top = folderChildrenUri(vaultId, null) ?: return emptyList()
        val files = mutableListOf<Pair<Child, String>>()
        val folders = ArrayDeque(listOf(top to ""))
        while (folders.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (folder, path) = folders.removeFirst()
            for (child in runCatching { children(folder) }.getOrDefault(emptyList())) {
                if (child.isFolder) {
                    if (child.name.startsWith(".")) continue
                    val inside = DocumentsContract.buildChildDocumentsUriUsingTree(
                        child.uri,
                        DocumentsContract.getDocumentId(child.uri),
                    )
                    folders.add(inside to if (path.isEmpty()) child.name else "$path / ${child.name}")
                } else if (child.name.endsWith(".md") && child.size <= MAX_SEARCHED_FILE_BYTES) {
                    files += child to path
                }
            }
        }

        val stale = files.map { it.first }.filter { file ->
            val known = linkCache[file.uri.toString()]
            known == null || file.modified == 0L || known.modified != file.modified || known.size != file.size
        }
        for (group in stale.chunked(PREVIEWS_AT_ONCE * 2)) {
            // The lock keeps a half-written save from being read.
            fileLock.withLock {
                coroutineScope {
                    group.map { file ->
                        async(Dispatchers.IO) {
                            val id = file.uri.toString()
                            val bytes = readBytes(file.uri)
                            if (bytes == null) {
                                linkCache.remove(id)
                            } else {
                                val content = TextCodec.decode(bytes).content
                                linkCache[id] =
                                    CachedLinks(file.modified, file.size, NoteLinks.of(content), NoteTags.of(content))
                            }
                        }
                    }.awaitAll()
                }
            }
        }

        return files.mapNotNull { (file, path) ->
            val id = file.uri.toString()
            linkCache[id]?.let { LinkedNote(id, file.name, path, file.modified, it.links, it.tags) }
        }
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
            if (deleted) {
                movePin(noteId, null)
                decodedCache.remove(noteId)
                journal.remove(noteId)
            }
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

    /** A file as one listing of its folder describes it. */
    private class Child(
        val uri: Uri,
        val name: String,
        val isFolder: Boolean,
        val modified: Long,
        val size: Long,
    )

    private data class CachedPreview(val modified: Long, val size: Long, val text: String)

    private class CachedLinks(val modified: Long, val size: Long, val links: NoteLinks, val tags: List<String>)

    // One query for the whole folder. Asking a DocumentFile for each name, type
    // and date is a query every time, which is slow with hundreds of notes.
    private fun children(childrenUri: Uri): List<Child> {
        val found = mutableListOf<Child>()
        context.contentResolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_SIZE,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1) ?: continue
                found += Child(
                    uri = DocumentsContract.buildDocumentUriUsingTree(childrenUri, cursor.getString(0)),
                    name = name,
                    isFolder = cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR,
                    modified = cursor.getLong(3),
                    size = cursor.getLong(4),
                )
            }
        }
        return found
    }

    /** Everything in the folders among [top], however deep. Skips dot folders. */
    private suspend fun below(top: List<Child>): List<Child> {
        val found = mutableListOf<Child>()
        val folders = ArrayDeque(top.filter { it.isFolder && !it.name.startsWith(".") })
        while (folders.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val folder = folders.removeFirst().uri
            val inside = runCatching {
                children(
                    DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getDocumentId(folder)),
                )
            }.getOrDefault(emptyList())
            found += inside
            folders.addAll(inside.filter { it.isFolder && !it.name.startsWith(".") })
        }
        return found
    }

    /** Lists a folder: at once with the previews already known, then again as
     *  the others are read, top of the list first. */
    private suspend fun FlowCollector<FolderContents>.emitFolder(vaultId: String, folderId: String?) {
        val childrenUri = folderChildrenUri(vaultId, folderId)
        val listed = childrenUri?.let { runCatching { children(it) }.getOrNull() }
        if (listed == null) {
            emit(FolderContents(name = "", folders = emptyList(), notes = emptyList()))
            return
        }
        val key = folderKey(vaultId, folderId)
        val name = folderCache[key]?.name ?: openFolder(vaultId, folderId)?.name.orEmpty()
        val folders = listed
            // Dot folders (.obsidian, .trash, .git) hold app data, not notes.
            .filter { it.isFolder && !it.name.startsWith(".") }
            .map { Folder(id = it.uri.toString(), name = it.name) }
            .sortedBy { it.name.lowercase() }
        // "Notes" holds every note in the vault, as on the desktop.
        val inside = if (folderId == null) listed + below(listed) else listed
        val pins = readPins(vaultId).orEmpty().toSet()
        val pinned = if (pins.isEmpty()) {
            emptySet()
        } else {
            inside.map { it.uri.toString() }.filter { pinPath(it) in pins }.toSet()
        }
        // Pinned notes first, as on the desktop; newest first within each part.
        val files = inside
            .filter { !it.isFolder && it.name.endsWith(".md") }
            .sortedWith(compareByDescending<Child> { it.uri.toString() in pinned }.thenByDescending { it.modified })

        fun known(file: Child) = previewCache[file.uri.toString()]
        suspend fun emitNow() {
            val notes = files.map { file ->
                Note(
                    id = file.uri.toString(),
                    vaultId = vaultId,
                    title = titleOf(file.name),
                    // An old preview is better than none until the new one is in.
                    preview = known(file)?.text.orEmpty(),
                    updatedAt = Instant.ofEpochMilli(file.modified),
                    pinned = file.uri.toString() in pinned,
                )
            }
            val contents = FolderContents(name = name, folders = folders, notes = notes)
            folderCache[key] = contents
            emit(contents)
        }

        emitNow()
        val stale = files.filter { file ->
            known(file).let { it == null || it.modified != file.modified || it.size != file.size }
        }
        stale.chunked(PREVIEWS_PER_UPDATE).forEach { batch ->
            batch.chunked(PREVIEWS_AT_ONCE).forEach { few ->
                coroutineScope {
                    few.map { file ->
                        async {
                            val text = readPreview(file.uri, titleOf(file.name))
                            previewCache[file.uri.toString()] = CachedPreview(file.modified, file.size, text)
                        }
                    }.awaitAll()
                }
            }
            emitNow()
        }
    }

    private fun titleOf(fileName: String) = fileName.removeSuffix(".md").ifBlank { "Untitled" }

    private fun toNote(file: DocumentFile, vaultId: String, withPreview: Boolean): Note {
        val title = titleOf(file.name.orEmpty())
        val preview = if (withPreview) readPreview(file.uri, title) else ""
        return Note(
            id = file.uri.toString(),
            vaultId = vaultId,
            title = title,
            preview = preview,
            updatedAt = Instant.ofEpochMilli(file.lastModified()),
        )
    }

    private fun readPreview(uri: Uri, title: String): String {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return ""
        return NoteListText.preview(TextCodec.decode(bytes).content, title)
    }

    private companion object {
        // Shared by every instance: a recreated activity gets a new repository,
        // and its read must not catch the old one's last save half-written.
        val fileLock = Mutex()
        val markerLock = Any()
        val pinsLock = Any()

        // Kept while the app runs, so going back to a folder shows it at once.
        val folderCache = ConcurrentHashMap<String, FolderContents>()
        val previewCache = ConcurrentHashMap<String, CachedPreview>()
        val linkCache = ConcurrentHashMap<String, CachedLinks>()
        val tagsCache = ConcurrentHashMap<String, Map<String, List<String>>>()
        val treeCache = ConcurrentHashMap<String, FolderNode>()

        const val PREVIEWS_AT_ONCE = 8
        const val PREVIEWS_PER_UPDATE = 48
        const val MAX_SEARCHED_FILE_BYTES = 5L * 1024 * 1024
        const val SETTLE_MS = 500L
        const val MARKER_SCAN_DEPTH = 4
        const val MARKER_SCAN_MAX_FOLDERS = 2000
    }
}
