package com.rushi.wrriter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteLinksTest {
    private fun rename(text: String, folder: String = "Career", shared: Boolean = false) =
        LinkRename.rewrite(text, "Old name", "New name", folder, shared)

    @Test
    fun wikiLinksKeepTheirLabelHeadingFolderAndCase() {
        assertEquals(
            "[[New name]] [[New name|shown]] [[New name#Part|x]] [[Career/New name.md]]",
            rename("[[old name]] [[Old name|shown]] [[Old name#Part|x]] [[Career/Old name.md]]"),
        )
    }

    @Test
    fun otherNamesAndCodeAreLeftAlone() {
        val text = "[[Old name 2]] [[Other]] `[[Old name]]`\n```\n[[Old name]]\n[a](Old%20name.md)\n```\n"
        assertEquals(text, rename(text))
    }

    @Test
    fun aSharedNameChangesOnlyLinksThatGiveTheFolder() {
        assertEquals(
            "[[Old name]] [[Career/New name]] [[Home/Old name]] [a](Old%20name.md)",
            rename("[[Old name]] [[Career/Old name]] [[Home/Old name]] [a](Old%20name.md)", shared = true),
        )
    }

    @Test
    fun markdownLinksKeepTheirPathAndLabel() {
        assertEquals(
            "[a](New%20name.md) [b](../Career/New%20name.md#Part) [c](<New name.md>) [d](https://x.com/Old%20name.md)",
            rename("[a](Old%20name.md) [b](../Career/Old%20name.md#Part) [c](<Old name.md>) [d](https://x.com/Old%20name.md)"),
        )
    }

    @Test
    fun linksAreFoundWithTheLineTheyAreFirstOn() {
        val links = NoteLinks.of("intro\n- see [[Folder/Plan|the plan]] today\nagain [[plan]]\n[x](Notes/Other.md)")
        assertEquals("- see [[Folder/Plan|the plan]] today", links.wiki["plan"])
        assertEquals(setOf("other"), links.markdown)
        assertTrue(links.has("PLAN"))
    }
}
