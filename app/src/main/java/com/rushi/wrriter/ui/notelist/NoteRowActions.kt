package com.rushi.wrriter.ui.notelist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import com.rushi.wrriter.data.RenameResult
import com.rushi.wrriter.data.VaultRepository
import com.rushi.wrriter.domain.Note
import com.rushi.wrriter.domain.NoteName
import com.rushi.wrriter.domain.NoteNameCheck
import com.rushi.wrriter.ui.theme.WrriterTheme
import kotlinx.coroutines.launch

/** A note's card in a list: tap opens it, long-press shows Rename and Delete. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoteCard(
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClickLabel = "Rename or delete",
                    onLongClick = { menuOpen = true },
                ),
            content = content,
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; onRename() })
            DropdownMenuItem(text = { Text("Delete") }, onClick = { menuOpen = false; onDelete() })
        }
    }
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
