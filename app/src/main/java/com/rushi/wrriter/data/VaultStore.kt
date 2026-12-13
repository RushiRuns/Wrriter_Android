package com.rushi.wrriter.data

import android.content.Context
import com.rushi.wrriter.domain.Place
import com.rushi.wrriter.domain.Vault

/**
 * Persists which folders were opened as vaults. Just the list of (id, name, uri)
 * triples; the files themselves stay on disk, read through SAF each time.
 */
class VaultStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadVaults(): List<Vault> {
        val ids = prefs.getStringSet(KEY_VAULT_IDS, emptySet()).orEmpty()
        return ids.mapNotNull { id ->
            val name = prefs.getString(nameKey(id), null) ?: return@mapNotNull null
            val uri = prefs.getString(uriKey(id), null) ?: return@mapNotNull null
            Vault(id = id, name = name, uri = uri)
        }
    }

    fun loadLastVaultId(): String? = prefs.getString(KEY_LAST_VAULT, null)

    fun saveLastVaultId(id: String) {
        prefs.edit().putString(KEY_LAST_VAULT, id).apply()
    }

    fun loadPlace(vaultId: String) = Place(
        folderId = prefs.getString(folderKey(vaultId), null),
        noteId = prefs.getString(noteKey(vaultId), null),
    )

    fun savePlace(vaultId: String, place: Place) {
        prefs.edit()
            .putString(folderKey(vaultId), place.folderId)
            .putString(noteKey(vaultId), place.noteId)
            .apply()
    }

    fun saveVault(vault: Vault) {
        val ids = prefs.getStringSet(KEY_VAULT_IDS, emptySet()).orEmpty().toMutableSet()
        ids.add(vault.id)
        prefs.edit()
            .putStringSet(KEY_VAULT_IDS, ids)
            .putString(nameKey(vault.id), vault.name)
            .putString(uriKey(vault.id), vault.uri)
            .apply()
    }

    private fun nameKey(id: String) = "vault_name_$id"
    private fun uriKey(id: String) = "vault_uri_$id"
    private fun folderKey(id: String) = "vault_folder_$id"
    private fun noteKey(id: String) = "vault_note_$id"

    private companion object {
        const val PREFS_NAME = "wrriter_vaults"
        const val KEY_VAULT_IDS = "vault_ids"
        const val KEY_LAST_VAULT = "last_vault"
    }
}
