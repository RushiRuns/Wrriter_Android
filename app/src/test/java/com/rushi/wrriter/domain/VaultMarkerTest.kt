package com.rushi.wrriter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultMarkerTest {
    @Test
    fun writesWhatTheDesktopWrites() {
        // JSON.stringify({ version: 1, vaultId }, null, 2)
        assertEquals("{\n  \"version\": 1,\n  \"vaultId\": \"abc-123\"\n}", VaultMarker.content("abc-123"))
    }

    @Test
    fun readsTheIdHoweverTheFileIsLaidOut() {
        assertEquals("abc", VaultMarker.idIn(VaultMarker.content("abc")))
        assertEquals("abc", VaultMarker.idIn("""{"vaultId":" abc ","version":1}"""))
    }

    @Test
    fun aFileWithoutAnIdHasNone() {
        assertNull(VaultMarker.idIn(""))
        assertNull(VaultMarker.idIn("""{"version": 1}"""))
        assertNull(VaultMarker.idIn("""{"vaultId": "  "}"""))
    }

    @Test
    fun knowsAFolderInsideAnother() {
        assertTrue(VaultMarker.isInside("primary:Docs/Notes/Sub", "primary:Docs/Notes"))
        assertTrue(VaultMarker.isInside("primary:docs/notes/Sub", "primary:Docs/Notes"))
        assertTrue(VaultMarker.isInside("primary:Docs", "primary:"))
    }

    @Test
    fun theSameOrASimilarlyNamedFolderIsNotInside() {
        assertFalse(VaultMarker.isInside("primary:Docs/Notes", "primary:Docs/Notes"))
        assertFalse(VaultMarker.isInside("primary:Docs/Notes 2", "primary:Docs/Notes"))
        assertFalse(VaultMarker.isInside("primary:Docs", "primary:Docs/Notes"))
    }
}
