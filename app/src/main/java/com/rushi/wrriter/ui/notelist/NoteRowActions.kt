package com.rushi.wrriter.ui.notelist

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.rushi.wrriter.R
import com.rushi.wrriter.data.CreateFolderResult
import com.rushi.wrriter.data.MoveResult
import com.rushi.wrriter.data.RenameResult
import com.rushi.wrriter.data.VaultRepository
import com.rushi.wrriter.domain.Folder
import com.rushi.wrriter.domain.Note
import com.rushi.wrriter.domain.NoteName
import com.rushi.wrriter.domain.NoteNameCheck
import com.rushi.wrriter.ui.theme.WrriterTheme
import kotlinx.coroutines.launch

/** A note's row in a list: tap opens it, long-press selects it and shows its menu.
 *  [content] gets told whether the row is selected, to pick its text colours. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoteRowContainer(
    onClick: () -> Unit,
    pinned: Boolean,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable ColumnScope.(selected: Boolean) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(WrriterTheme.radii.small)
                .background(if (menuOpen) WrriterTheme.colors.pick else Color.Transparent)
                .combinedClickable(
                    onClick = onClick,
                    onLongClickLabel = "Pin, rename, move or delete",
                    onLongClick = { menuOpen = true },
                )
                .padding(horizontal = WrriterTheme.spacing.s4, vertical = WrriterTheme.spacing.s3),
        ) {
            content(menuOpen)
        }
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            modifier = Modifier.width(224.dp),
            shape = WrriterTheme.radii.large,
            containerColor = WrriterTheme.colors.popover,
            border = BorderStroke(1.dp, WrriterTheme.colors.line),
        ) {
            NoteMenuItem(if (pinned) "Unpin note" else "Pin note", R.drawable.ic_pin, WrriterTheme.colors.tx) {
                menuOpen = false
                onTogglePin()
            }
            NoteMenuItem("Rename", R.drawable.ic_pencil, WrriterTheme.colors.tx) { menuOpen = false; onRename() }
            NoteMenuItem("Move", R.drawable.ic_folder_move, WrriterTheme.colors.tx) { menuOpen = false; onMove() }
            NoteMenuItem("Delete", R.drawable.ic_trash, WrriterTheme.colors.danger) { menuOpen = false; onDelete() }
        }
    }
}

@Composable
private fun NoteMenuItem(label: String, @DrawableRes icon: Int, color: Color, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, style = WrriterTheme.textStyles.ui) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp)) },
        colors = MenuDefaults.itemColors(textColor = color, leadingIconColor = color),
        onClick = onClick,
        modifier = Modifier
            .padding(horizontal = WrriterTheme.spacing.s2)
            .clip(WrriterTheme.radii.small),
    )
}

/** Asks for a new name for [note] and renames it. Calls [onRenamed] once it has changed. */
@Composable
fun RenameNoteDialog(
    note: Note,
    repository: VaultRepository,
    onRenamed: () -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf(TextFieldValue(note.title, selection = TextRange(0, note.title.length))) }
    var problem by remember { mutableStateOf<String?>(null) }
    var isWorking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun rename() {
        val check = NoteName.check(input.text)
        if (check is NoteNameCheck.Problem) {
            problem = check.message
            return
        }
        val newTitle = (check as NoteNameCheck.Ok).title
        if (newTitle == note.title) {
            onDismiss()
            return
        }
        if (isWorking) return
        isWorking = true
        scope.launch {
            when (repository.renameNote(note.id, newTitle)) {
                is RenameResult.Renamed -> onRenamed()
                RenameResult.NameTaken -> problem = "A note with that name already exists here."
                RenameResult.Failed -> problem = "Couldn't rename this note."
            }
            isWorking = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isWorking) onDismiss() },
        title = { Text("Rename note") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                    problem = null
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { rename() }),
                isError = problem != null,
                supportingText = problem?.let { message -> { Text(message) } },
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = ::rename, enabled = !isWorking) { Text("Rename") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !isWorking) { Text("Cancel") } },
    )
}

/** Asks before permanently deleting [note]. Calls [onDeleted] once the file is gone. */
@Composable
fun DeleteNoteDialog(
    note: Note,
    repository: VaultRepository,
    onDeleted: () -> Unit,
    onDismiss: () -> Unit,
) {
    var failed by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!isWorking) onDismiss() },
        title = { Text("Delete \"${note.title}\"?") },
        text = {
            Text(
                if (failed) "Couldn't delete this note." else "This deletes the file and can't be undone.",
                color = if (failed) WrriterTheme.colors.danger else Color.Unspecified,
            )
        },
        confirmButton = {
            TextButton(
                enabled = !isWorking,
                onClick = {
                    isWorking = true
                    scope.launch {
                        if (repository.deleteNote(note.id)) onDeleted() else failed = true
                        isWorking = false
                    }
                },
            ) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !isWorking) { Text("Cancel") } },
    )
}

private data class Place(val id: String?, val name: String)

/** Lets you walk through the vault's folders and move [note] into one. Calls
 *  [onMoved] once the file is in its new folder. */
@Composable
fun MoveNoteDialog(
    note: Note,
    vaultId: String,
    repository: VaultRepository,
    onMoved: () -> Unit,
    onDismiss: () -> Unit,
) {
    var path by remember { mutableStateOf(listOf(Place(null, "Top folder"))) }
    var problem by remember { mutableStateOf<String?>(null) }
    var isWorking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val here = path.last()
    val contents by remember(here.id) { repository.observeFolder(vaultId, here.id) }.collectAsState(initial = null)

    AlertDialog(
        onDismissRequest = { if (!isWorking) onDismiss() },
        title = { Text("Move \"${note.title}\"") },
        text = {
            Column {
                Text(
                    path.joinToString(" / ") { it.name },
                    style = WrriterTheme.textStyles.label,
                    color = WrriterTheme.colors.tx2,
                )
                if (path.size > 1) {
                    TextButton(onClick = { path = path.dropLast(1); problem = null }) { Text("Up one folder") }
                }
                val folders = contents?.folders.orEmpty()
                if (contents != null && folders.isEmpty()) {
                    Text(
                        "No folders in here.",
                        style = WrriterTheme.textStyles.small,
                        color = WrriterTheme.colors.tx3,
                        modifier = Modifier.padding(vertical = WrriterTheme.spacing.s2),
                    )
                }
                LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                    items(folders, key = { it.id }) { folder ->
                        FolderRow(
                            name = folder.name,
                            enabled = !isWorking,
                            onClick = {
                                path = path + Place(folder.id, folder.name)
                                problem = null
                            },
                        )
                    }
                }
                problem?.let {
                    Text(it, style = WrriterTheme.textStyles.small, color = WrriterTheme.colors.danger)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isWorking,
                onClick = {
                    isWorking = true
                    scope.launch {
                        when (repository.moveNote(vaultId, note.id, here.id)) {
                            is MoveResult.Moved -> onMoved()
                            MoveResult.NameTaken -> problem = "A note with that name is already in this folder."
                            MoveResult.Failed -> problem = "Couldn't move this note."
                        }
                        isWorking = false
                    }
                },
            ) { Text("Move here") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !isWorking) { Text("Cancel") } },
    )
}

/** Asks for a name and creates a folder inside [parentFolderId]. */
@Composable
fun NewFolderDialog(
    vaultId: String,
    parentFolderId: String?,
    repository: VaultRepository,
    onCreated: (Folder) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf(TextFieldValue("")) }
    var problem by remember { mutableStateOf<String?>(null) }
    var isWorking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun create() {
        val check = NoteName.checkFolder(input.text)
        if (check is NoteNameCheck.Problem) {
            problem = check.message
            return
        }
        if (isWorking) return
        isWorking = true
        scope.launch {
            when (val result = repository.createFolder(vaultId, parentFolderId, (check as NoteNameCheck.Ok).title)) {
                is CreateFolderResult.Created -> onCreated(result.folder)
                CreateFolderResult.NameTaken -> problem = "Something with that name already exists here."
                CreateFolderResult.Failed -> problem = "Couldn't create this folder."
            }
            isWorking = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isWorking) onDismiss() },
        title = { Text("New folder") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                    problem = null
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { create() }),
                isError = problem != null,
                supportingText = problem?.let { message -> { Text(message) } },
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = ::create, enabled = !isWorking) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !isWorking) { Text("Cancel") } },
    )
}
