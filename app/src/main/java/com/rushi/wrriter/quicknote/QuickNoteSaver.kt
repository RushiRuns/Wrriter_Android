package com.rushi.wrriter.quicknote

import android.content.Context
import android.widget.Toast
import com.rushi.wrriter.data.SafVaultRepository
import com.rushi.wrriter.data.VaultRepository
import com.rushi.wrriter.domain.QuickNote
import java.io.File
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Writes captures into the last used vault's Inbox, behind the user's back so
 * they can carry on at once. It outlives the popup and the button.
 */
object QuickNoteSaver {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    fun outbox(context: Context) = QuickNoteOutbox(File(context.noBackupFilesDir, "quick-notes"))

    /** Writes everything waiting. What can't be written stays for next time. */
    fun flush(context: Context, announce: Boolean) {
        val app = context.applicationContext
        scope.launch {
            lock.withLock {
                val outbox = outbox(app)
                val waiting = outbox.all()
                if (waiting.isEmpty()) return@withLock
                val repository = SafVaultRepository(app)
                var failed = false
                for (capture in waiting) {
                    if (runCatching { write(repository, capture) }.getOrDefault(false)) {
                        outbox.remove(capture.id)
                    } else {
                        failed = true
                    }
                }
                val message = when {
                    failed -> "Couldn't save your note. It's kept and will be tried again."
                    announce -> "Saved to ${QuickNote.FOLDER}"
                    else -> return@withLock
                }
                withContext(Dispatchers.Main) { Toast.makeText(app, message, Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private suspend fun write(repository: VaultRepository, capture: Capture): Boolean {
        val vaultId = repository.startVaultId() ?: return false
        val folderId = repository.ensureFolder(vaultId, QuickNote.FOLDER) ?: return false
        val name = QuickNote.fileName(capture.title, capture.body, LocalDateTime.now())
        return repository.createNote(vaultId, folderId, name, QuickNote.content(capture.title, capture.body)) != null
    }
}
