package com.rushi.wrriter.domain

import com.rushi.wrriter.domain.markdown.Links

/**
 * The notes one note links to, by name in lower case. [wiki] holds each
 * `[[link]]` with the first line it is on; [markdown] the `[text](Note.md)` ones.
 */
data class NoteLinks(val wiki: Map<String, String>, val markdown: Set<String>) {
    fun has(name: String): Boolean = name.lowercase().let { it in wiki || it in markdown }

    companion object {
        fun of(text: String): NoteLinks {
            val wiki = LinkedHashMap<String, String>()
            for (link in WikiLinks.find(text)) {
                val name = link.target.lowercase()
                if (name !in wiki) wiki[name] = WikiLinks.firstLinkTo(text, link.target).orEmpty()
            }
            val markdown = LinkRename.markdownLink.findAll(text)
                .mapNotNull { Links.noteTarget(it.groupValues[1])?.lowercase() }
                .toSet()
            return NoteLinks(wiki, markdown)
        }
    }
}

/** Points the links to a renamed note at its new name, as the desktop app does. */
object LinkRename {
    private val wikiLink = Regex("""\[\[([^\[\]\n]+?)\]\]""")
    val markdownLink = Regex("""\]\((<[^<>\n]+>|(?:[^()\s]|\([^()\s]*\))+)\)""")
    private val inlineCode = Regex("""(`+)[^\n]*?\1""")

    /**
     * [text] with its links to [oldName] pointing at [newName]. [folder] is where
     * the renamed note is ("Work/Plans", empty at the top). If another note still
     * has the old name ([shared]), only links that give the folder are changed,
     * since the others may mean that one. Links shown as code are left alone.
     */
    fun rewrite(text: String, oldName: String, newName: String, folder: String, shared: Boolean): String {
        val code = codeRanges(text)
        fun isCode(at: Int) = code.any { at in it }
        // A [[link]] cannot hold these.
        val wikiSafe = newName.none { it in "[]|#" }

        val wikiDone = wikiLink.replace(text) { match ->
            val inside = match.groupValues[1]
            val path = inside.substringBefore('|').substringBefore('#')
            val rest = inside.substring(path.length)
            val given = path.substringBeforeLast('/', "")
            val last = path.substringAfterLast('/')
            val name = last.trim()
            val hasSuffix = name.endsWith(".md", ignoreCase = true)
            val matches = (if (hasSuffix) name.dropLast(3).trim() else name).equals(oldName, ignoreCase = true)
            val meansThisOne = if (given.isEmpty()) !shared else isIn(folder, given.trim().trim('/'))
            if (!wikiSafe || !matches || !meansThisOne || isCode(match.range.first)) {
                match.value
            } else {
                val prefix = if ('/' in path) "$given/" else ""
                "[[$prefix$newName${if (hasSuffix) ".md" else ""}$rest]]"
            }
        }
        if (shared) return wikiDone

        // Found again, since the first pass may have moved what follows.
        val codeAfter = codeRanges(wikiDone)
        return markdownLink.replace(wikiDone) { match ->
            val address = match.groupValues[1]
            val matches = Links.noteTarget(address).equals(oldName, ignoreCase = true)
            if (!matches || codeAfter.any { match.range.first in it }) {
                match.value
            } else {
                val angled = address.startsWith("<")
                val bare = address.removeSurrounding("<", ">")
                val path = bare.substringBefore('#')
                val renamed = path.substring(0, path.lastIndexOf('/') + 1) +
                    (if (angled) newName else encode(newName)) +
                    path.takeLast(3) + bare.substring(path.length)
                if (angled) "](<$renamed>)" else "]($renamed)"
            }
        }
    }

    private fun isIn(folder: String, given: String): Boolean =
        folder.equals(given, ignoreCase = true) || folder.endsWith("/$given", ignoreCase = true)

    private fun encode(name: String): String = name
        .replace("%", "%25").replace(" ", "%20").replace("#", "%23")
        .replace("(", "%28").replace(")", "%29")

    /** Where the text is code: fenced blocks and `inline` pieces. */
    private fun codeRanges(text: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        var start = 0
        var fence: String? = null
        for (line in text.split('\n')) {
            val trimmed = line.trimStart()
            val open = fence
            if (open != null) {
                ranges += start..start + line.length
                if (trimmed.startsWith(open)) fence = null
            } else if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                ranges += start..start + line.length
                fence = trimmed.take(3)
            } else {
                inlineCode.findAll(line).forEach { ranges += start + it.range.first..start + it.range.last }
            }
            start += line.length + 1
        }
        return ranges
    }
}
