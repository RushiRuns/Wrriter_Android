package com.rushi.wrriter.quicknote

import android.content.Context
import com.rushi.wrriter.domain.QuickNote

/** Whether the floating button is on, where it sits, where its notes go, and
 *  what has been typed into the popup but not saved yet. */
class QuickNotePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("wrriter_quick_note", Context.MODE_PRIVATE)

    var isEnabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()

    /** The side of the screen the button rests on, and how far down it is. */
    var isOnLeft: Boolean
        get() = prefs.getBoolean("left", false)
        set(value) = prefs.edit().putBoolean("left", value).apply()

    var height: Float
        get() = prefs.getFloat("height", 0.4f)
        set(value) = prefs.edit().putFloat("height", value).apply()

    /** Where captures in this vault go: a path from its top folder, "" being
     *  that folder itself. Inbox until another is chosen. */
    fun folder(vaultId: String): String = prefs.getString("folder_$vaultId", null) ?: QuickNote.FOLDER

    fun setFolder(vaultId: String, path: String) = prefs.edit().putString("folder_$vaultId", path).apply()

    var draftTitle: String
        get() = prefs.getString("title", "").orEmpty()
        set(value) = prefs.edit().putString("title", value).apply()

    var draftBody: String
        get() = prefs.getString("body", "").orEmpty()
        set(value) = prefs.edit().putString("body", value).apply()

    fun clearDraft() = prefs.edit().remove("title").remove("body").apply()
}
