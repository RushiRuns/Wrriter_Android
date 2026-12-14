package com.rushi.wrriter.ui.notelist

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rushi.wrriter.R
import com.rushi.wrriter.data.VaultRepository
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import com.rushi.wrriter.domain.FolderNode
import com.rushi.wrriter.domain.FolderTree
import com.rushi.wrriter.ui.sidebar.Sidebar
import com.rushi.wrriter.domain.Note
import com.rushi.wrriter.domain.NoteListText
import com.rushi.wrriter.domain.NoteSearch
import com.rushi.wrriter.domain.SearchResults
import com.rushi.wrriter.ui.theme.WrriterTheme
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import com.rushi.wrriter.domain.InlineTags
import com.rushi.wrriter.ui.tags.TagActionsDialog
import com.rushi.wrriter.ui.tags.TagStrip

/** Replaces the desktop's note-list pane with a full screen showing one folder:
 *  its subfolders, then its notes. Opening either pushes a new screen onto the
 *  back stack, so Back goes up one level. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteListScreen(
    vaultId: String,
    folderId: String?,
    repository: VaultRepository,
    /** The sidebar's open folders, kept above this screen so they stay open. */
    expandedFolders: Set<String>,
    onSetExpanded: (Set<String>) -> Unit,
    onOpenFolder: (folderId: String?) -> Unit,
    onOpenNote: (Note) -> Unit,
    onSwitchVault: (vaultId: String) -> Unit,
    /** The tag whose notes are shown, or null for all of them. */
    tagFilter: String? = null,
    onFilter: (String?) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // Bumped after a rename or delete here, so the list and any search re-read the disk.
    var reload by remember { mutableIntStateOf(0) }
    var renaming by remember { mutableStateOf<Note?>(null) }
    var deleting by remember { mutableStateOf<Note?>(null) }
    var moving by remember { mutableStateOf<Note?>(null) }
    var creatingFolder by remember { mutableStateOf(false) }
    // Only watched while the app is on screen, and read afresh when it returns.
    val contents by remember(vaultId, folderId, reload) { repository.observeFolder(vaultId, folderId) }
        .collectAsStateWithLifecycle(initialValue = repository.cachedFolder(vaultId, folderId))
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++ }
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

    val context = LocalContext.current
    fun togglePin(note: Note) {
        scope.launch {
            if (!repository.setPinned(vaultId, note.id, !note.pinned)) {
                val problem = if (note.pinned) "Couldn't unpin this note." else "Couldn't pin this note."
                Toast.makeText(context, problem, Toast.LENGTH_SHORT).show()
            }
            reload++
        }
    }

    // Tags are offered on the list of all notes, not inside a folder.
    var noteTags by remember(vaultId) { mutableStateOf(repository.cachedNoteTags(vaultId)) }
    var heldTag by remember { mutableStateOf<String?>(null) }
    if (folderId == null) {
        LaunchedEffect(vaultId, reload, contents) { noteTags = repository.noteTags(vaultId) }
    }
    val allTags = remember(noteTags) {
        InlineTags.unique(noteTags?.values?.flatten().orEmpty()).sortedBy { it.lowercase() }
    }
    val filter = tagFilter?.takeIf { folderId == null }
    // A tag that is gone, renamed or deleted here or elsewhere, filters nothing.
    LaunchedEffect(filter, noteTags) {
        if (filter != null && noteTags != null && allTags.none { InlineTags.isUnder(it, filter) }) onFilter(null)
    }

    fun changeTag(change: suspend () -> Boolean) {
        heldTag = null
        scope.launch {
            if (!change()) Toast.makeText(context, "Some notes couldn't be changed.", Toast.LENGTH_LONG).show()
            reload++
        }
    }

    val drawer = rememberDrawerState(DrawerValue.Closed)
    var tree by remember(vaultId) { mutableStateOf(repository.cachedFolderTree(vaultId)) }
    // Read again each time the sidebar opens, so its counts are current.
    val isDrawerOpening = drawer.targetValue == DrawerValue.Open
    LaunchedEffect(vaultId, reload, isDrawerOpening, resumes, contents) {
        tree = repository.folderTree(vaultId) ?: tree
    }
    // Makes sure the folder on screen can be seen in the sidebar.
    LaunchedEffect(tree == null) {
        val root = tree ?: return@LaunchedEffect
        if (folderId != null) onSetExpanded(expandedFolders + FolderTree.parentsOf(root, folderId))
    }
    // After the search's handler, so an open sidebar closes first.
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !isSearching,
        drawerContent = {
            Sidebar(
                vaultId = vaultId,
                folderId = folderId,
                tree = tree,
                expanded = expandedFolders,
                onToggle = { id ->
                    onSetExpanded(if (id in expandedFolders) expandedFolders - id else expandedFolders + id)
                },
                repository = repository,
                onOpenFolder = { id ->
                    scope.launch {
                        // Closed first, so it isn't still open on the way back.
                        drawer.close()
                        if (id != folderId) onOpenFolder(id)
                    }
                },
                onNewFolder = { creatingFolder = true },
                onSwitchVault = { id ->
                    scope.launch {
                        drawer.close()
                        onSwitchVault(id)
                    }
                },
            )
        },
    ) {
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
                            textStyle = WrriterTheme.textStyles.read,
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
                            style = WrriterTheme.textStyles.ui.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    if (isSearching) {
                        IconButton(onClick = { closeSearch() }) {
                            Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = "Back")
                        }
                    } else {
                        IconButton(onClick = { scope.launch { drawer.open() } }) {
                            Icon(painterResource(R.drawable.ic_sidebar), contentDescription = "Folders and vaults")
                        }
                    }
                },
                actions = {
                    if (!isSearching) {
                        IconButton(onClick = { isSearching = true }) {
                            Icon(painterResource(R.drawable.ic_search), contentDescription = "Search")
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
                Icon(painterResource(R.drawable.ic_compose), contentDescription = "New note")
            }
        },
    ) { padding ->
        if (isSearching) {
            SearchResultsList(
                query = settledQuery,
                results = results,
                onOpenNote = onOpenNote,
                onTogglePin = ::togglePin,
                onRenameNote = { renaming = it },
                onMoveNote = { moving = it },
                onDeleteNote = { deleting = it },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .padding(horizontal = WrriterTheme.spacing.s2),
            )
            return@Scaffold
        }
        val notes = contents?.notes.orEmpty().filter { note ->
            filter == null || noteTags?.get(note.id).orEmpty().any { InlineTags.isUnder(it, filter) }
        }
        if (contents != null && filter == null && notes.isEmpty()) {
            Text(
                if (folderId != null && contents?.name.isNullOrEmpty()) {
                    "This folder was moved or deleted outside Wrriter."
                } else if (folderId == null || contents?.folders.isNullOrEmpty()) {
                    "No notes here yet."
                } else {
                    "No notes here. Its folders are in the sidebar."
                },
                style = WrriterTheme.textStyles.ui,
                color = WrriterTheme.colors.tx2,
                modifier = Modifier.padding(padding).padding(WrriterTheme.spacing.s5),
            )
        }
        val (pinned, others) = notes.partition { it.pinned }
        val listState = rememberLazyListState()
        // A pin adds rows above the ones on screen; at the top, stay at the top
        // so they can be seen.
        LaunchedEffect(pinned.map { it.id }) {
            if (listState.firstVisibleItemIndex <= 1) listState.scrollToItem(0)
        }
        val row: @Composable (Note) -> Unit = { note ->
            NoteRow(
                note = note,
                onClick = { onOpenNote(note) },
                onTogglePin = { togglePin(note) },
                onRename = { renaming = note },
                onMove = { moving = note },
                onDelete = { deleting = note },
            )
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
        if (folderId == null && allTags.isNotEmpty()) {
            TagStrip(tags = allTags, selected = filter, onSelect = onFilter, onHold = { heldTag = it })
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = WrriterTheme.spacing.s2),
            verticalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s1),
            // Room to scroll the last note out from under the new note button.
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            // The desktop's two groups, named only when something is pinned.
            if (pinned.isNotEmpty()) {
                item(key = "pinned-label") { SectionLabel("Pinned") }
                items(pinned, key = { it.id }) { row(it) }
                if (others.isNotEmpty()) item(key = "notes-label") { SectionLabel("Notes") }
            }
            items(others, key = { it.id }) { row(it) }
        }
        }
    }
    }

    heldTag?.let { tag ->
        TagActionsDialog(
            tag = tag,
            count = noteTags?.values?.count { tags -> tags.any { InlineTags.isUnder(it, tag) } },
            onRename = { to ->
                if (filter != null) onFilter(InlineTags.renamed(filter, tag, to))
                changeTag { repository.renameTag(vaultId, tag, to) }
            },
            onDelete = { changeTag { repository.deleteTag(vaultId, tag) } },
            onDismiss = { heldTag = null },
        )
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
            onCreated = {
                creatingFolder = false
                // Open the parent so the new folder can be seen.
                if (folderId != null) onSetExpanded(expandedFolders + folderId)
                reload++
            },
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
private fun NoteRow(
    note: Note,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    val date = remember(note.updatedAt) { NoteListText.date(note.updatedAt, Instant.now(), ZoneId.systemDefault()) }
    NoteRowContainer(
        onClick = onClick,
        pinned = note.pinned,
        onTogglePin = onTogglePin,
        onRename = onRename,
        onMove = onMove,
        onDelete = onDelete,
    ) { selected ->
        val colors = WrriterTheme.colors
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s2),
        ) {
            if (note.pinned) {
                Icon(
                    painterResource(R.drawable.ic_pin),
                    contentDescription = "Pinned",
                    tint = if (selected) colors.onPick else colors.tx3,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                note.title,
                style = WrriterTheme.textStyles.ui.copy(fontWeight = FontWeight.SemiBold),
                color = if (selected) colors.onPick else colors.tx,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(date, style = WrriterTheme.textStyles.small, color = if (selected) colors.onPick2 else colors.tx3)
        Text(
            note.preview,
            style = WrriterTheme.textStyles.small,
            color = if (selected) colors.onPick2 else colors.tx2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
