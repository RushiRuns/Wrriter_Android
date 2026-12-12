package com.rushi.wrriter.domain

import com.rushi.wrriter.domain.markdown.TextCodec

/**
 * A note can be changed by another app or a sync tool while it is being edited
 * here. As on the desktop, what was typed stays in the note and the other
 * version is kept in a copy beside it.
 */
object OutsideChange {
    /**
     * True if writing [writing] over [onDisk] would lose text this app never
     * had. [replacing] is what the editor believes the file holds.
     * [failedWrite] is what an earlier save tried to write before failing, which
     * can leave the start of it in the file.
     */
    fun wouldBeLost(onDisk: ByteArray, replacing: String, writing: String, failedWrite: ByteArray? = null): Boolean {
        val text = TextCodec.decode(onDisk).content
        if (text == replacing || text == writing) return false
        val isOwnLeftover = failedWrite != null &&
            onDisk.size <= failedWrite.size &&
            onDisk.indices.all { onDisk[it] == failedWrite[it] }
        return !isOwnLeftover
    }

    /** The desktop's names for the copy: "Name (External)", then "Name (External 2)". */
    fun copyName(title: String, number: Int, label: String = "External"): String =
        if (number <= 1) "$title ($label)" else "$title ($label $number)"
}
