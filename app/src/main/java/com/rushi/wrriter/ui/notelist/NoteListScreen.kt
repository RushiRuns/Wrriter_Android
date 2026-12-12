package com.rushi.wrriter.ui.notelist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import com.rushi.wrriter.R
import com.rushi.wrriter.data.VaultRepository
import com.rushi.wrriter.domain.Folder
import com.rushi.wrriter.domain.Note
import com.rushi.wrriter.domain.NoteSearch
import com.rushi.wrriter.domain.SearchResults
import com.rushi.wrriter.ui.theme.WrriterTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Replaces the desktop's note-list pane with a full screen showing one folder:
 *  its subfolders, then its notes. Opening either pushes a new screen onto the
 *  back stack, so Back goes up one level. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteListScreen(
    vaultId: String,
    folderId: String?,
    repository: VaultRepository,
    onOpenFolder: (Folder) -> Unit,
    onOpenNote: (Note) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Bumped after a rename or delete here, so the list and any search re-read the disk.
    var reload by remember { mutableIntStateOf(0) }
    var renaming by remember { mutableStateOf<Note?>(null) }
    var deleting by remember { mutableStateOf<Note?>(null) }
    var moving by remember { mutableStateOf<Note?>(null) }
    var creatingFolder by remember { mutableStateOf(false) }
    val contents by remember(vaultId, folderId, reload) { repository.observeFolder(vaultId, folderId) }
        .collectAsState(initial = null)
    val scope = rememberCoroutineScope()

    // Search covers the whole vault, whichever folder this screen is showing.
    // It starts a moment after typing stops so each letter doesn't rescan the vault.
    var isSearching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var settledQuery by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(query) {
        delay(SEARCH_DELAY_MS)
        settledQuery = query
    }
    val results by remember(vaultId, isSearching, settledQuery, reload) {
        if (isSearching && settledQuery.trim().length >= NoteSearch.MIN_QUERY_LENGTH) {
            repository.searchNotes(vaultId, settledQuery)
        } else {
            flowOf<SearchResults?>(null)
        }
    }.collectAsState(initial = null)
    fun closeSearch() {
        isSearching = false
        query = ""
        settledQuery = ""
    }
    BackHandler(enabled = isSearching) { closeSearch() }

    Scaffold(
        modifier = modifier,
        containerColor = WrriterTheme.colors.list,
        topBar = {
            TopAppBar(
                title = {
                    if (isSearching) {
                        val focus = remember { FocusRequester() }
                        LaunchedEffect(Unit) { focus.requestFocus() }
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Search notes") },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focus),
                        )
                    } else {
                        Text(
                            if (folderId == null) "Notes" else contents?.name.orEmpty(),
                            style = WrriterTheme.textStyles.h2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { if (isSearching) closeSearch() else onBack() }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (!isSearching) {
                        IconButton(onClick = { creatingFolder = true }) {
                            Icon(painterResource(R.drawable.ic_folder), contentDescription = "New folder")
                        }
                        IconButton(onClick = { isSearching = true }) {
                            Icon(Icons.Default.Search, contentDescription = "Search")
                        }
                    } else if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!isSearching) FloatingActionButton(onClick = {
                scope.launch {
                    repository.createNote(vaultId, folderId)?.let(onOpenNote)
                }
            }) {
                Icon(Icons.Default.Add, contentDescription = "New note")
            }
        },
    ) { padding ->
        if (isSearching) {
            SearchResultsList(
                query = settledQuery,
                results = results,
                onOpenNote = onOpenNote,
                onRenameNote = { renaming = it },
                onMoveNote = { moving = it },
                onDeleteNote = { deleting = it },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .padding(WrriterTheme.spacing.s4),
            )
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(WrriterTheme.spacing.s4),
            verticalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s2),
        ) {
            items(contents?.folders.orEmpty(), key = { it.id }) { folder ->
                FolderRow(folder = folder, onClick = { onOpenFolder(folder) })
            }
            items(contents?.notes.orEmpty(), key = { it.id }) { note ->
                NoteRow(
                    note = note,
                    onClick = { onOpenNote(note) },
                    onRename = { renaming = note },
                    onMove = { moving = note },
                    onDelete = { deleting = note },
                )
            }
        }
    }

    renaming?.let { note ->
        RenameNoteDialog(
            note = note,
            repository = repository,
            onRenamed = { renaming = null; reload++ },
            onDismiss = { renaming = null },
        )
    }
    moving?.let { note ->
        MoveNoteDialog(
            note = note,
            vaultId = vaultId,
            repository = repository,
            onMoved = { moving = null; reload++ },
            onDismiss = { moving = null },
        )
    }
    if (creatingFolder) {
        NewFolderDialog(
            vaultId = vaultId,
            parentFolderId = folderId,
            repository = repository,
            onCreated = { creatingFolder = false; reload++ },
            onDismiss = { creatingFolder = false },
        )
    }
    deleting?.let { note ->
        DeleteNoteDialog(
            note = note,
            repository = repository,
            onDeleted = { deleting = null; reload++ },
            onDismiss = { deleting = null },
        )
    }
}

private const val SEARCH_DELAY_MS = 300L

@Composable
private fun FolderRow(folder: Folder, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(WrriterTheme.spacing.s3),
            horizontalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_folder),
                contentDescription = "Folder",
                tint = WrriterTheme.colors.vaultPersonal,
            )
            Text(folder.name, style = WrriterTheme.textStyles.ui, color = WrriterTheme.colors.tx)
        }
    }
}

@Composable
private fun NoteRow(note: Note, onClick: () -> Unit, onRename: () -> Unit, onMove: () -> Unit, onDelete: () -> Unit) {
    NoteCard(onClick = onClick, onRename = onRename, onMove = onMove, onDelete = onDelete) {
        Column(modifier = Modifier.padding(WrriterTheme.spacing.s3)) {
            Text(note.title, style = WrriterTheme.textStyles.ui, color = WrriterTheme.colors.tx)
            Text(
                note.preview,
                style = WrriterTheme.textStyles.small,
                color = WrriterTheme.colors.tx2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
