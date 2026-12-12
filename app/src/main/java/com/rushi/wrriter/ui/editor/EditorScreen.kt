package com.rushi.wrriter.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.rushi.wrriter.data.RenameResult
import com.rushi.wrriter.data.VaultRepository
import com.rushi.wrriter.domain.NoteName
import com.rushi.wrriter.domain.NoteNameCheck
import com.rushi.wrriter.ui.theme.WrriterTheme
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val AUTOSAVE_DEBOUNCE_MS = 600L

/**
 * Stand-in for the real editor: a plain text field with the Markdown styled in
 * place ([MarkdownTransformation]), not a WYSIWYG one. TipTap has no Android
 * port, so building an equivalent rich editor is its own later
 * milestone; what matters now is that loading and saving go through the same
 * byte-preserving path ([VaultRepository.readNoteContent] /
 * [VaultRepository.saveNoteContent]) the real editor will use.
 *
 * Saves are debounced while typing (so every keystroke doesn't hit disk) and
 * flushed immediately when the user goes back or the app is backgrounded, so
 * neither drops the last few hundred milliseconds of typing.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun EditorScreen(
    noteId: String,
    repository: VaultRepository,
    onBack: () -> Unit,
    /** Called with the note's new id after a rename; the screen is then reopened on it. */
    onRenamed: (newNoteId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var title by remember { mutableStateOf("") }
    var field by remember { mutableStateOf(TextFieldValue("")) }
    var isLoaded by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var lastSaved by remember { mutableStateOf("") }
    var saveFailed by remember { mutableStateOf(false) }
    var askToLeave by remember { mutableStateOf(false) }
    var isLeaving by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf<TextFieldValue?>(null) }
    var renameProblem by remember { mutableStateOf<String?>(null) }
    var isRenaming by remember { mutableStateOf(false) }
    var askToDelete by remember { mutableStateOf(false) }
    var deleteFailed by remember { mutableStateOf(false) }
    var isDeleted by remember { mutableStateOf(false) }
    val saveMutex = remember { Mutex() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(noteId) {
        title = repository.getNote(noteId)?.title.orEmpty()
        val content = repository.readNoteContent(noteId)
        if (content == null) {
            // isLoaded stays false, so nothing can be saved over the file.
            loadFailed = true
            return@LaunchedEffect
        }
        field = TextFieldValue(content)
        lastSaved = content
        isLoaded = true
    }

    // Returns false if there are changes that couldn't be written.
    // NonCancellable: once a save is under way it has to finish, even if another
    // keystroke restarts the debounce or the screen is torn down.
    suspend fun saveIfChanged(): Boolean = withContext(NonCancellable) {
        saveMutex.withLock {
            val text = field.text
            // A failed write can leave the file half-written, so after one, save
            // again even if the text is back to what was last saved.
            // Once the file is deleted a save must not bring it back.
            if (isLoaded && !isDeleted && (saveFailed || text != lastSaved)) {
                saveFailed = !repository.saveNoteContent(noteId, text)
                if (!saveFailed) lastSaved = text
            }
            !saveFailed
        }
    }

    LaunchedEffect(field.text, isLoaded) {
        if (!isLoaded || (field.text == lastSaved && !saveFailed)) return@LaunchedEffect
        delay(AUTOSAVE_DEBOUNCE_MS)
        saveIfChanged()
    }

    fun saveNowAndLeave() {
        if (isLeaving) return
        isLeaving = true
        scope.launch {
            if (saveIfChanged()) {
                onBack()
            } else {
                isLeaving = false
                askToLeave = true
            }
        }
    }

    // Saves first so the text is on disk under the old name, then renames. A
    // renamed file can have a new id, so the screen is reopened on that one.
    fun renameTo(input: String) {
        val check = NoteName.check(input)
        if (check is NoteNameCheck.Problem) {
            renameProblem = check.message
            return
        }
        val newTitle = (check as NoteNameCheck.Ok).title
        if (newTitle == title) {
            renameInput = null
            return
        }
        if (isRenaming) return
        isRenaming = true
        scope.launch {
            if (!saveIfChanged()) {
                renameProblem = "Couldn't save your changes first, so the name wasn't changed."
            } else {
                when (val result = repository.renameNote(noteId, newTitle)) {
                    is RenameResult.Renamed -> {
                        renameInput = null
                        onRenamed(result.note.id)
                    }
                    RenameResult.NameTaken -> renameProblem = "A note with that name already exists here."
                    RenameResult.Failed -> renameProblem = "Couldn't rename this note."
                }
            }
            isRenaming = false
        }
    }

    fun deleteNote() {
        if (isLeaving) return
        isLeaving = true
        scope.launch {
            val deleted = withContext(NonCancellable) {
                saveMutex.withLock {
                    repository.deleteNote(noteId).also { if (it) isDeleted = true }
                }
            }
            if (deleted) {
                askToDelete = false
                onBack()
            } else {
                isLeaving = false
                deleteFailed = true
            }
        }
    }

    // The system back button and gesture take the same path as the top bar arrow.
    BackHandler { saveNowAndLeave() }

    // A backgrounded app can be killed before the debounce fires. UNDISPATCHED
    // starts the save right away, in case the activity is destroyed next (as it
    // is on rotation).
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { saveIfChanged() }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(title, style = WrriterTheme.textStyles.h2) },
                navigationIcon = {
                    IconButton(onClick = { saveNowAndLeave() }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (isLoaded) {
                        IconButton(onClick = {
                            renameProblem = null
                            renameInput = TextFieldValue(title, selection = TextRange(0, title.length))
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = "Rename")
                        }
                        IconButton(onClick = {
                            deleteFailed = false
                            askToDelete = true
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete")
                        }
                    }
                },
            )
        },
    ) { padding ->
        // The app draws edge to edge, so it has to make room for the keyboard
        // itself. Consuming the Scaffold's insets first stops the navigation
        // bar's height being counted twice.
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .consumeWindowInsets(padding)
            .imePadding()
            .padding(WrriterTheme.spacing.s4)
        val colors = WrriterTheme.colors
        val textStyle = WrriterTheme.textStyles.read.copy(color = colors.tx)
        val markdown = remember(colors) { MarkdownTransformation(colors) }

        // No text field until the note is in: anything typed before then would
        // be thrown away by the load.
        if (loadFailed) {
            Text(
                "Couldn't open this note. Go back and try again.",
                style = textStyle,
                modifier = contentModifier,
            )
        } else if (isLoaded) {
            Column(contentModifier) {
                if (saveFailed) {
                    Text(
                        "Couldn't save your changes.",
                        style = textStyle.copy(color = WrriterTheme.colors.danger),
                        modifier = Modifier.padding(bottom = WrriterTheme.spacing.s4),
                    )
                }
                // The text field doesn't scroll its parent to the cursor by
                // itself, so do it when the cursor moves, the text changes or
                // the keyboard changes how much room there is.
                var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                var visibleHeight by remember { mutableIntStateOf(0) }
                val cursor = remember { BringIntoViewRequester() }
                LaunchedEffect(field.selection, textLayout, visibleHeight) {
                    val layout = textLayout ?: return@LaunchedEffect
                    // The layout can be a frame behind the text.
                    val end = field.selection.end.coerceAtMost(layout.layoutInput.text.length)
                    cursor.bringIntoView(layout.getCursorRect(end))
                }

                BasicTextField(
                    value = field,
                    onValueChange = { field = it },
                    textStyle = textStyle,
                    visualTransformation = markdown,
                    onTextLayout = { textLayout = it },
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { visibleHeight = it.height }
                        .verticalScroll(rememberScrollState())
                        .bringIntoViewRequester(cursor),
                )
            }
        }
    }

    renameInput?.let { input ->
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        AlertDialog(
            onDismissRequest = { if (!isRenaming) renameInput = null },
            title = { Text("Rename note") },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        renameInput = it
                        renameProblem = null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { renameTo(input.text) }),
                    isError = renameProblem != null,
                    supportingText = renameProblem?.let { message -> { Text(message) } },
                    modifier = Modifier.focusRequester(focus),
                )
            },
            confirmButton = {
                TextButton(onClick = { renameTo(input.text) }, enabled = !isRenaming) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameInput = null }, enabled = !isRenaming) { Text("Cancel") }
            },
        )
    }

    if (askToDelete) {
        AlertDialog(
            onDismissRequest = { if (!isLeaving) askToDelete = false },
            title = { Text("Delete \"$title\"?") },
            text = {
                Text(
                    if (deleteFailed) "Couldn't delete this note."
                    else "This deletes the file and can't be undone.",
                    color = if (deleteFailed) WrriterTheme.colors.danger else Color.Unspecified,
                )
            },
            confirmButton = {
                TextButton(onClick = { deleteNote() }, enabled = !isLeaving) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { askToDelete = false }, enabled = !isLeaving) { Text("Cancel") }
            },
        )
    }

    if (askToLeave) {
        AlertDialog(
            onDismissRequest = { askToLeave = false },
            title = { Text("Couldn't save your changes") },
            text = { Text("If you leave now, they may be lost.") },
            confirmButton = {
                TextButton(onClick = { askToLeave = false }) { Text("Keep editing") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        askToLeave = false
                        isLeaving = true
                        onBack()
                    },
                ) { Text("Leave anyway") }
            },
        )
    }
}
