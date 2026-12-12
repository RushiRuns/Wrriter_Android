package com.rushi.wrriter.quicknote

import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/** A capture waiting to be written into [folder] of a vault. */
data class Capture(val id: String, val title: String, val body: String, val vaultId: String, val folder: String)

/**
 * Captures that have been saved on screen but may not be in the vault yet. The
 * popup closes at once, so the text is held here, on the phone's own storage,
 * until the note is really written.
 */
class QuickNoteOutbox(private val dir: File) {
    /** Null if the text couldn't be stored. */
    fun add(title: String, body: String, vaultId: String, folder: String): Capture? = runCatching {
        dir.mkdirs()
        // A line each for the vault, folder and title; the rest is the note.
        val capture = Capture(UUID.randomUUID().toString(), title.replace('\n', ' '), body, vaultId, folder)
        val partial = File(dir, "${capture.id}.tmp")
        FileOutputStream(partial).use { stream ->
            stream.write("$vaultId\n$folder\n${capture.title}\n${capture.body}".toByteArray(Charsets.UTF_8))
            stream.fd.sync()
        }
        check(partial.renameTo(File(dir, capture.id)))
        capture
    }.getOrNull()

    /** Oldest first. */
    fun all(): List<Capture> = dir.listFiles().orEmpty()
        .filter { !it.name.endsWith(".tmp") }
        .sortedBy { it.lastModified() }
        .mapNotNull { file ->
            runCatching {
                val (vaultId, folder, title, body) = file.readText(Charsets.UTF_8).split('\n', limit = 4)
                Capture(file.name, title, body, vaultId, folder)
            }.getOrNull()
        }

    fun remove(id: String) {
        File(dir, id).delete()
    }
}
