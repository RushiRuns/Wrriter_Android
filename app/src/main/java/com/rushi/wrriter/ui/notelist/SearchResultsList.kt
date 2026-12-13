package com.rushi.wrriter.ui.notelist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.rushi.wrriter.domain.Note
import com.rushi.wrriter.domain.NoteSearch
import com.rushi.wrriter.domain.SearchHit
import com.rushi.wrriter.domain.SearchResults
import com.rushi.wrriter.ui.theme.WrriterTheme

/** What the search shows under the search box. [results] is null until a search has started. */
@Composable
fun SearchResultsList(
    query: String,
    results: SearchResults?,
    onOpenNote: (Note) -> Unit,
    onTogglePin: (Note) -> Unit,
    onRenameNote: (Note) -> Unit,
    onMoveNote: (Note) -> Unit,
    onDeleteNote: (Note) -> Unit,
    modifier: Modifier = Modifier,
) {
    val words = NoteSearch.words(query)

    if (query.trim().length < NoteSearch.MIN_QUERY_LENGTH) {
        Message("Type at least ${NoteSearch.MIN_QUERY_LENGTH} letters to search every note in this vault.", modifier)
        return
    }
    if (results == null) return
    if (results.hits.isEmpty() && results.finished) {
        Message("No notes match.", modifier)
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s1),
    ) {
        items(results.hits, key = { it.note.id }) { hit ->
            SearchRow(
                hit = hit,
                words = words,
                onClick = { onOpenNote(hit.note) },
                onTogglePin = { onTogglePin(hit.note) },
                onRename = { onRenameNote(hit.note) },
                onMove = { onMoveNote(hit.note) },
                onDelete = { onDeleteNote(hit.note) },
            )
        }
        item {
            val footer = when {
                results.limited -> "Showing the first ${NoteSearch.MAX_RESULTS} matches. Type more to narrow them down."
                !results.finished -> "Searching…"
                else -> null
            }
            if (footer != null) {
                Text(
                    footer,
                    style = WrriterTheme.textStyles.small,
                    color = WrriterTheme.colors.tx3,
                    modifier = Modifier.padding(WrriterTheme.spacing.s3),
                )
            }
        }
    }
}

@Composable
private fun Message(text: String, modifier: Modifier) {
    Text(
        text,
        style = WrriterTheme.textStyles.ui,
        color = WrriterTheme.colors.tx2,
        modifier = modifier.padding(WrriterTheme.spacing.s4),
    )
}

@Composable
private fun SearchRow(
    hit: SearchHit,
    words: List<String>,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    NoteRowContainer(
        onClick = onClick,
        pinned = hit.note.pinned,
        onTogglePin = onTogglePin,
        onRename = onRename,
        onMove = onMove,
        onDelete = onDelete,
    ) { selected ->
        val colors = WrriterTheme.colors
        Text(
            highlighted(hit.note.title, words),
            style = WrriterTheme.textStyles.ui.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) colors.onPick else colors.tx,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (hit.folderPath.isNotEmpty()) {
            Text(
                hit.folderPath,
                style = WrriterTheme.textStyles.label,
                color = if (selected) colors.onPick2 else colors.tx3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (hit.snippet.isNotEmpty()) {
            Text(
                highlighted(hit.snippet, words),
                style = WrriterTheme.textStyles.small,
                color = if (selected) colors.onPick2 else colors.tx2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** [text] with the search words in bold on a highlight. */
@Composable
private fun highlighted(text: String, words: List<String>): AnnotatedString {
    val style = SpanStyle(fontWeight = FontWeight.Bold, background = WrriterTheme.colors.mark)
    return buildAnnotatedString {
        append(text)
        NoteSearch.ranges(text, words).forEach { addStyle(style, it.first, it.last + 1) }
    }
}
