package com.rushi.wrriter.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderTreeTest {
    private fun folder(name: String, vararg children: FolderNode) =
        FolderNode(id = name, name = name, noteCount = 0, children = children.toList())

    private val root = FolderNode(null, "Vault", 0, listOf(folder("Life", folder("Fitness", folder("Runs"))), folder("Ideas")))

    private fun visible(expanded: Set<String>) =
        FolderTree.visibleRows(root, expanded).map { "${it.depth}:${it.folder.name}" }

    @Test
    fun closedFoldersHideTheirFolders() {
        assertEquals(listOf("0:Life", "0:Ideas"), visible(emptySet()))
    }

    @Test
    fun openFoldersShowTheirFoldersIndented() {
        assertEquals(listOf("0:Life", "1:Fitness", "0:Ideas"), visible(setOf("Life")))
    }

    @Test
    fun aFolderInsideAClosedOneStaysHidden() {
        assertEquals(listOf("0:Life", "0:Ideas"), visible(setOf("Fitness")))
    }

    @Test
    fun findsWhatMustBeOpenToSeeAFolder() {
        assertEquals(listOf("Life", "Fitness"), FolderTree.parentsOf(root, "Runs"))
        assertEquals(emptyList<String>(), FolderTree.parentsOf(root, "Ideas"))
    }
}
