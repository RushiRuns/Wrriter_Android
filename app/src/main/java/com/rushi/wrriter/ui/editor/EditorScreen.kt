package com.rushi.wrriter.ui.editor

import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.foundation.layout.Box
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.rushi.wrriter.R
import com.rushi.wrriter.domain.markdown.Block
import com.rushi.wrriter.domain.markdown.Blocks
import com.rushi.wrriter.domain.markdown.ImageBlock
import com.rushi.wrriter.domain.markdown.TableBlock
import com.rushi.wrriter.data.RenameResult
import com.rushi.wrriter.data.SaveResult
import com.rushi.wrriter.data.VaultRepository
import com.rushi.wrriter.domain.FrontMatter
import com.rushi.wrriter.domain.NoteListText
import com.rushi.wrriter.domain.NoteName
import com.rushi.wrriter.domain.NoteNameCheck
import com.rushi.wrriter.domain.SearchHit
import com.rushi.wrriter.domain.WikiLinks
import com.rushi.wrriter.domain.markdown.Links
import com.rushi.wrriter.domain.markdown.MarkdownStyle
import com.rushi.wrriter.domain.markdown.MarkdownHighlighter
import com.rushi.wrriter.ui.theme.WrriterTheme
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val AUTOSAVE_DEBOUNCE_MS = 600L

/** From the start of the first selected line to the end of the last one. */
private fun selectedLines(text: String, selection: TextRange): IntRange {
    val start = text.lastIndexOf('\n', selection.min - 1) + 1
    val end = text.indexOf('\n', selection.max).let { if (it < 0) text.length else it }
    return start..end
}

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
    /** The vault this note is in, which links between notes need. Blank turns links off. */
    vaultId: String,
    repository: VaultRepository,
    onBack: () -> Unit,
    /** Opens another note, such as one a [[link]] points at. */
    onOpenNote: (noteId: String) -> Unit,
    /** Called with the note's new id after a rename; the screen is then reopened on it. */
    onRenamed: (newNoteId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var title by remember { mutableStateOf("") }
    var updatedAt by remember { mutableStateOf<Instant?>(null) }
    var field by remember { mutableStateOf(TextFieldValue("")) }
    var isLoaded by remember { mutableStateOf(false) }
    // The note's properties block, which is kept out of the text field.
    var header by remember { mutableStateOf("") }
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
    var isOpeningLink by remember { mutableStateOf(false) }
    var missingLink by remember { mutableStateOf<String?>(null) }
    var showLinkedFrom by remember { mutableStateOf(false) }
    var linkedFrom by remember { mutableStateOf<List<SearchHit>?>(null) }
    // The name of the copy made when the note turned out to have changed elsewhere.
    var outsideCopy by rememberSaveable { mutableStateOf<String?>(null) }
    val saveMutex = remember { Mutex() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(noteId) {
        val note = repository.getNote(noteId)
        title = note?.title.orEmpty()
        updatedAt = note?.updatedAt
        val content = repository.readNoteContent(noteId)
        if (content == null) {
            // isLoaded stays false, so nothing can be saved over the file.
            loadFailed = true
            return@LaunchedEffect
        }
        val parts = FrontMatter.split(content)
        header = parts.header
        field = TextFieldValue(parts.body)
        lastSaved = content
        isLoaded = true
    }

    // The whole file, as it would be saved.
    fun fullText() = FrontMatter.join(header, field.text)

    // Returns false if there are changes that couldn't be written.
    // NonCancellable: once a save is under way it has to finish, even if another
    // keystroke restarts the debounce or the screen is torn down.
    suspend fun saveIfChanged(): Boolean = withContext(NonCancellable) {
        saveMutex.withLock {
            val text = fullText()
            // A failed write can leave the file half-written, so after one, save
            // again even if the text is back to what was last saved.
            // Once the file is deleted a save must not bring it back.
            if (isLoaded && !isDeleted && (saveFailed || text != lastSaved)) {
                val result = repository.saveNoteContent(noteId, text, replacing = lastSaved)
                saveFailed = result == SaveResult.Failed
                if (!saveFailed) {
                    lastSaved = text
                    updatedAt = Instant.now()
                }
                if (result is SaveResult.SavedKeepingCopy) outsideCopy = result.copyName
            }
            !saveFailed
        }
    }

    LaunchedEffect(field.text, isLoaded) {
        if (!isLoaded || (fullText() == lastSaved && !saveFailed)) return@LaunchedEffect
        delay(AUTOSAVE_DEBOUNCE_MS)
        saveIfChanged()
    }

    // For saves made just before this screen goes away, where the notice on it
    // would be missed.
    suspend fun saveBeforeLeaving(): Boolean {
        val copyBefore = outsideCopy
        val saved = saveIfChanged()
        val copy = outsideCopy
        if (copy != null && copy != copyBefore) {
            Toast.makeText(context, "Changed elsewhere. That version is saved as $copy.", Toast.LENGTH_LONG).show()
        }
        return saved
    }

    // With nothing unsaved, a change made elsewhere is simply shown.
    suspend fun reloadIfUnchanged() = saveMutex.withLock {
        if (!isLoaded || isDeleted || saveFailed || fullText() != lastSaved) return@withLock
        val onDisk = repository.readNoteContent(noteId) ?: return@withLock
        // Checked again: something may have been typed while the file was read.
        if (onDisk == lastSaved || fullText() != lastSaved) return@withLock
        val parts = FrontMatter.split(onDisk)
        header = parts.header
        val cursor = field.selection.start.coerceAtMost(parts.body.length)
        field = TextFieldValue(parts.body, TextRange(cursor))
        lastSaved = onDisk
        updatedAt = repository.getNote(noteId)?.updatedAt
    }

    // While the note is on screen, and each time it comes back to it.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(noteId, isLoaded) {
        if (!isLoaded) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            repository.noteChanges(noteId).collect { reloadIfUnchanged() }
        }
    }

    fun saveNowAndLeave() {
        if (isLeaving) return
        isLeaving = true
        scope.launch {
            if (saveBeforeLeaving()) {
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
            if (!saveBeforeLeaving()) {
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

    // Saves first so nothing typed is lost, then opens the note a link points at.
    fun openNoteAfterSaving(noteIdToOpen: String) {
        if (isOpeningLink) return
        isOpeningLink = true
        scope.launch {
            if (saveBeforeLeaving()) onOpenNote(noteIdToOpen)
            isOpeningLink = false
        }
    }

    fun openLink(target: String) {
        if (isOpeningLink) return
        isOpeningLink = true
        scope.launch {
            if (saveBeforeLeaving()) {
                val found = repository.findNoteByTitle(vaultId, target)
                if (found != null) onOpenNote(found.id) else missingLink = target
            }
            isOpeningLink = false
        }
    }

    LaunchedEffect(showLinkedFrom) {
        if (showLinkedFrom) {
            linkedFrom = null
            linkedFrom = repository.findLinksTo(vaultId, title)
        }
    }

    val uriHandler = LocalUriHandler.current

    // A web address goes to the browser; a link to a .md file opens that note.
    fun followAddress(address: String) {
        val web = Links.webAddress(address)
        if (web != null) {
            runCatching { uriHandler.openUri(web) }
                .onFailure { Toast.makeText(context, "No app can open this link.", Toast.LENGTH_SHORT).show() }
        } else if (vaultId.isNotEmpty()) {
            Links.noteTarget(address)?.let(::openLink)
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
                // The note usually starts with its title, so only name it up
                // here when it doesn't.
                title = {
                    if (isLoaded && !NoteListText.isTitleHeading(field.text.substringBefore('\n').trim(), title)) {
                        Text(
                            title,
                            style = WrriterTheme.textStyles.ui.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = WrriterTheme.colors.ed),
                navigationIcon = {
                    IconButton(onClick = { saveNowAndLeave() }) {
                        Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = "Back")
                    }
                },
                actions = {
                    if (isLoaded) {
                        IconButton(onClick = {
                            renameProblem = null
                            renameInput = TextFieldValue(title, selection = TextRange(0, title.length))
                        }) {
                            Icon(painterResource(R.drawable.ic_pencil), contentDescription = "Rename")
                        }
                        IconButton(onClick = {
                            deleteFailed = false
                            askToDelete = true
                        }) {
                            Icon(painterResource(R.drawable.ic_trash), contentDescription = "Delete")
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
            .padding(horizontal = 20.dp, vertical = WrriterTheme.spacing.s2)
        val colors = WrriterTheme.colors
        val textStyle = WrriterTheme.textStyles.read.copy(color = colors.tx)
        var isFocused by remember { mutableStateOf(false) }
        val styles = remember(field.text) { MarkdownHighlighter.highlight(field.text) }
        val found = remember(field.text) { Blocks.find(field.text) }
        val codeBlocks = remember(field.text) { Blocks.code(field.text) }
        // The lines being typed on, which keep their formatting characters.
        val revealed = if (isFocused) selectedLines(field.text, field.selection) else null
        // A table shows as a table until the cursor goes into it.
        val blocks = remember(found, revealed) {
            found.filter { revealed == null || revealed.last < it.start || revealed.first > it.end }
        }
        val spans = remember(styles, blocks) { styles.outside(blocks) }
        val shown = remember(spans, blocks) { shownText(spans, blocks) }
        // How tall each block came out when drawn, by the text it was drawn from.
        val blockHeights = remember { mutableStateMapOf<String, Int>() }
        fun blockKey(block: Block) = field.text.substring(block.start, block.end)
        val density = LocalDensity.current
        // Pictures read so far, by the path the note gives.
        val pictures = remember(noteId) { mutableStateMapOf<String, Picture>() }
        val collapsed = blocks.map { block ->
            val guess = with(density) {
                when (block) {
                    is TableBlock -> (44 * block.rows.size).dp.roundToPx()
                    is ImageBlock -> 196.dp.roundToPx()
                }
            }
            Collapsed(block, with(density) { (blockHeights[blockKey(block)] ?: guess).toSp() })
        }
        val markdown = remember(colors, spans, revealed, collapsed) {
            MarkdownTransformation(colors, spans, revealed, collapsed)
        }
        val editorFocus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current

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
                outsideCopy?.let { copy ->
                    Text(
                        "This note was changed outside Wrriter. That version is saved as \u201c$copy\u201d.",
                        style = WrriterTheme.textStyles.ui,
                        color = WrriterTheme.colors.tx2,
                    )
                    TextButton(onClick = { outsideCopy = null }) { Text("OK") }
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
                    val end = shown.cursor(field.selection.end)
                        .coerceAtMost(layout.layoutInput.text.length)
                    cursor.bringIntoView(layout.getCursorRect(end))
                }

                // Inside the note the desktop uses greys of the text colour, not the accent.
                val selectionColors = TextSelectionColors(
                    handleColor = colors.tx2,
                    backgroundColor = colors.tx.copy(alpha = 0.16f),
                )
                val dateLine = updatedAt?.let { NoteListText.editorDate(it, ZoneId.systemDefault()) }.orEmpty()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onSizeChanged { visibleHeight = it.height }
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        dateLine,
                        style = WrriterTheme.textStyles.small,
                        color = colors.tx3,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = WrriterTheme.spacing.s4),
                    )
                    val globe = painterResource(R.drawable.ic_globe)
                    val currentSpans by rememberUpdatedState(spans)
                    val currentRevealed by rememberUpdatedState(revealed)
                    val currentShown by rememberUpdatedState(shown)
                    CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                        Box {
                        BasicTextField(
                            value = field,
                            onValueChange = { field = it },
                            textStyle = textStyle,
                            cursorBrush = SolidColor(colors.tx),
                            visualTransformation = markdown,
                            onTextLayout = { textLayout = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                // Tapping the empty space under a short note still starts typing.
                                .heightIn(min = with(LocalDensity.current) { visibleHeight.toDp() })
                                .onFocusChanged { isFocused = it.isFocused }
                                .bringIntoViewRequester(cursor)
                                .focusRequester(editorFocus)
                                .drawBehind {
                                    textLayout?.let { drawMarkdownDecorations(it, spans, colors, globe, shown) }
                                }
                                // A tap on a link follows it. On the line being
                                // typed on it places the cursor instead.
                                .openLinksOnTap(
                                    linkAt = { position ->
                                        textLayout?.let { layout ->
                                            linkUnder(layout, currentSpans, currentShown, position)
                                                ?.takeIf { currentRevealed?.contains(it.start) != true }
                                                ?.url
                                        }
                                    },
                                    open = ::followAddress,
                                ),
                        )
                        textLayout?.let { layout ->
                            CopyButtons(layout, shown, codeBlocks)
                            BlocksOverText(
                                layout = layout,
                                shown = shown,
                                blocks = blocks,
                                onHeight = { block, height -> blockHeights[blockKey(block)] = height },
                            ) { block ->
                                // Goes into the block's text, where it can be changed.
                                val edit = { at: Int ->
                                    field = field.copy(selection = TextRange(at.coerceIn(0, field.text.length)))
                                    editorFocus.requestFocus()
                                    keyboard?.show()
                                    Unit
                                }
                                when (block) {
                                    is TableBlock -> TableView(block, edit)
                                    is ImageBlock -> ImageView(
                                        image = block,
                                        pictures = pictures,
                                        read = { repository.readAttachment(noteId, it) },
                                        onEdit = edit,
                                    )
                                }
                            }
                        }
                        }
                    }
                }

                // Tapping a [[link]] only puts the cursor in it, so links can
                // still be edited; the button opens the one the cursor is in.
                val linkAtCursor = remember(field.text, field.selection, vaultId) {
                    if (vaultId.isEmpty() || !field.selection.collapsed) null
                    else WikiLinks.linkAt(field.text, field.selection.start)
                }
                val webLinkAtCursor = if (!isFocused || !field.selection.collapsed) null else spans.firstOrNull {
                    it.style == MarkdownStyle.WEB_LINK && field.selection.start in it.start..it.end &&
                        it.url?.let(Links::webAddress) != null
                }
                if (vaultId.isNotEmpty() || webLinkAtCursor != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (linkAtCursor != null) {
                            TextButton(
                                onClick = { openLink(linkAtCursor.target) },
                                enabled = !isOpeningLink,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    "Open \"${linkAtCursor.target}\"",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else if (webLinkAtCursor != null) {
                            TextButton(
                                onClick = { followAddress(webLinkAtCursor.url.orEmpty()) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Open link", modifier = Modifier.fillMaxWidth())
                            }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (vaultId.isNotEmpty()) {
                            TextButton(onClick = { showLinkedFrom = true }) { Text("Linked from") }
                        }
                    }
                }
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

    missingLink?.let { target ->
        val check = NoteName.check(target)
        AlertDialog(
            onDismissRequest = { missingLink = null },
            title = { Text("No note called \"$target\"") },
            text = { Text("There isn't a note with that name in this vault yet.") },
            confirmButton = {
                if (check is NoteNameCheck.Ok) {
                    TextButton(onClick = {
                        missingLink = null
                        scope.launch {
                            repository.createNote(vaultId, null, check.title)?.let { onOpenNote(it.id) }
                        }
                    }) { Text("Create it") }
                }
            },
            dismissButton = { TextButton(onClick = { missingLink = null }) { Text("Close") } },
        )
    }

    if (showLinkedFrom) {
        AlertDialog(
            onDismissRequest = { showLinkedFrom = false },
            title = { Text("Linked from") },
            text = {
                val hits = linkedFrom
                when {
                    hits == null -> Text("Looking through your notes…")
                    hits.isEmpty() -> Text("No notes link to \"$title\" yet. Type [[$title]] in another note to link to this one.")
                    else -> LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(hits, key = { it.note.id }) { hit ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showLinkedFrom = false
                                        openNoteAfterSaving(hit.note.id)
                                    }
                                    .padding(vertical = WrriterTheme.spacing.s2),
                            ) {
                                Text(hit.note.title, style = WrriterTheme.textStyles.ui, color = WrriterTheme.colors.tx)
                                Text(
                                    hit.snippet,
                                    style = WrriterTheme.textStyles.small,
                                    color = WrriterTheme.colors.tx2,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLinkedFrom = false }) { Text("Close") } },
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
