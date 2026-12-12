package com.rushi.wrriter.data

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/** A save that has started but isn't known to be whole: the note's file held
 *  [previous] and is being given [intended]. */
class PendingSave(val noteId: String, val intended: ByteArray, val previous: ByteArray)

enum class Recovery {
    /** The write finished after all. */
    ALREADY_SAVED,

    /** The file is untouched or cut short, so it can be written again. */
    FINISH_WRITE,

    /** The file is gone or holds something else, so the text goes in a copy. */
    KEEP_COPY,
}

/** What to do about [save], given what its file holds now ([onDisk] is null if
 *  it can't be read). */
fun recoveryFor(onDisk: ByteArray?, save: PendingSave): Recovery {
    if (onDisk == null) return Recovery.KEEP_COPY
    if (onDisk.contentEquals(save.intended)) return Recovery.ALREADY_SAVED
    val isCutShort = onDisk.size < save.intended.size &&
        onDisk.indices.all { onDisk[it] == save.intended[it] }
    return if (isCutShort || onDisk.contentEquals(save.previous)) Recovery.FINISH_WRITE else Recovery.KEEP_COPY
}

/**
 * Android's storage access can only rewrite a note's file in place, so a crash
 * or a flat battery halfway through would cut the note short. Each save is noted
 * here first, in the app's own storage, and crossed off once the file is whole.
 * Whatever is still here later is finished off.
 */
class SaveJournal(private val dir: File) {
    /** Returns false if it couldn't be noted, in which case don't write. */
    fun put(save: PendingSave): Boolean = runCatching {
        dir.mkdirs()
        val target = fileFor(save.noteId)
        // Written beside and then renamed, so an entry is never half there.
        val temp = File(dir, target.name + TEMP_SUFFIX)
        FileOutputStream(temp).use { stream ->
            val out = DataOutputStream(stream)
            out.writeUTF(save.noteId)
            listOf(save.intended, save.previous).forEach { bytes ->
                out.writeInt(bytes.size)
                out.write(bytes)
            }
            out.flush()
            stream.fd.sync()
        }
        // Android replaces the old entry in one step; the second try is for
        // Windows, where the unit tests run.
        check(temp.renameTo(target) || (target.delete() && temp.renameTo(target)))
    }.isSuccess

    fun get(noteId: String): PendingSave? = read(fileFor(noteId))

    fun all(): List<PendingSave> =
        dir.listFiles().orEmpty().filterNot { it.name.endsWith(TEMP_SUFFIX) }.mapNotNull(::read)

    fun remove(noteId: String) {
        fileFor(noteId).delete()
    }

    private fun read(file: File): PendingSave? = runCatching {
        DataInputStream(file.inputStream().buffered()).use { input ->
            val noteId = input.readUTF()
            fun bytes() = ByteArray(input.readInt()).also(input::readFully)
            val intended = bytes()
            PendingSave(noteId, intended = intended, previous = bytes())
        }
    }.getOrNull()

    private fun fileFor(noteId: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(noteId.toByteArray(Charsets.UTF_8))
        return File(dir, hash.joinToString("") { "%02x".format(it) })
    }

    private companion object {
        const val TEMP_SUFFIX = ".tmp"
    }
}
