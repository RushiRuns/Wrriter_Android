package com.rushi.wrriter.ui.editor

import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.foundation.layout.Box
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextMeasurer
import kotlinx.coroutines.Dispatchers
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
import com.rushi.wrriter.domain.markdown.MarkdownSpan
import com.rushi.wrriter.domain.markdown.MarkdownStyle
import com.rushi.wrriter.domain.markdown.MarkdownHighlighter
import com.rushi.wrriter.ui.theme.WrriterTheme
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import com.rushi.wrriter.domain.InlineTags
import com.rushi.wrriter.domain.NoteTags
import com.rushi.wrriter.ui.tags.NoteTagRow
import com.rushi.wrriter.ui.tags.TagActionsDialog
import com.rushi.wrriter.ui.tags.TagSheet
import com.rushi.wrriter.ui.tags.tagRowPlace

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
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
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
    /** Shows the list of the notes with a tag. */
    onShowTag: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var title by remember { mutableStateOf("") }
    var updatedAt by remember { mutableStateOf<Instant?>(null) }
    var field by remember { mutableStateOf(TextFieldValue("")) }
    var isLoaded by remember { mutableStateOf(false) }
    var isPinned by remember { mutableStateOf(false) }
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
    // Tags: what was typed last time round, the "+" panel and a tag held.
    var typedTags by remember { mutableStateOf(emptyList<String>()) }
    var isChoosingTags by remember { mutableStateOf(false) }
    var allTags by remember { mutableStateOf(emptyList<String>()) }
    var heldTag by remember { mutableStateOf<String?>(null) }
    var heldCount by remember { mutableStateOf<Int?>(null) }
    val saveMutex = remember { Mutex() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(noteId) {
        launch { isPinned = repository.isPinned(vaultId, noteId) }
        // Read side by side, so the text is in while the screen is still sliding.
        val details = async { repository.getNote(noteId) }
        val content = repository.readNoteContent(noteId)
        val note = details.await()
        title = note?.title.orEmpty()
        updatedAt = note?.updatedAt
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

    LaunchedEffect(field.text, header, isLoaded) {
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

    // Puts a tag on the note or takes it off. A typed one keeps its word.
    fun toggleTag(tag: String, on: Boolean) {
        val listed = NoteTags.listed(header)
        val has = listed.any { InlineTags.same(it, tag) } ||
            InlineTags.find(field.text).any { InlineTags.same(it.tag, tag) }
        if (on == has) return
        val next = if (on) listed + tag else listed.filterNot { InlineTags.same(it, tag) }
        val changedHeader = if (next == listed) header else NoteTags.withListed(header, next)
        if (changedHeader == null) {
            Toast.makeText(context, "Fix the properties at the top of this note first.", Toast.LENGTH_LONG).show()
            return
        }
        header = changedHeader
        if (!on) {
            val body = InlineTags.rewrite(field.text) { if (InlineTags.same(it, tag)) null else it }
            if (body != field.text) {
                field = TextFieldValue(body, TextRange(field.selection.start.coerceAtMost(body.length)))
            }
        }
    }

    // Renames or deletes a tag in every note, this one included.
    fun changeEverywhere(change: suspend () -> Boolean) {
        heldTag = null
        scope.launch {
            if (!saveBeforeLeaving()) return@launch
            if (!change()) {
                Toast.makeText(context, "Some notes couldn't be changed.", Toast.LENGTH_LONG).show()
            }
            typedTags = emptyList()
            reloadIfUnchanged()
        }
    }

    LaunchedEffect(isChoosingTags) {
        if (isChoosingTags && vaultId.isNotEmpty()) {
            saveIfChanged()
            allTags = InlineTags.unique(repository.noteTags(vaultId).values.flatten())
        }
    }
    LaunchedEffect(heldTag) {
        val tag = heldTag ?: return@LaunchedEffect
        heldCount = null
        saveIfChanged()
        heldCount = repository.noteTags(vaultId).values.count { tags -> tags.any { InlineTags.isUnder(it, tag) } }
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

    // A [[note]] link, or any other kind.
    fun openSpan(span: MarkdownSpan) {
        val address = span.url ?: return
        if (span.style != MarkdownStyle.LINK) {
            followAddress(address)
        } else if (vaultId.isNotEmpty()) {
            WikiLinks.targetOf(address)?.let(::openLink)
        }
    }

    // Read each time the screen comes back, as another device may have changed it.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch { isPinned = repository.isPinned(vaultId, noteId) }
    }

    fun togglePin() {
        scope.launch {
            val pin = !isPinned
            if (repository.setPinned(vaultId, noteId, pin)) {
                isPinned = pin
            } else {
                val problem = if (pin) "Couldn't pin this note." else "Couldn't unpin this note."
                Toast.makeText(context, problem, Toast.LENGTH_SHORT).show()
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
                        if (vaultId.isNotEmpty()) {
                            IconButton(onClick = ::togglePin) {
                                Icon(
                                    painterResource(if (isPinned) R.drawable.ic_pin_filled else R.drawable.ic_pin),
                                    contentDescription = if (isPinned) "Unpin note" else "Pin note",
                                )
                            }
                        }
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
        val typed = remember(field.text) { InlineTags.find(field.text) }
        val styles = remember(field.text, typed) {
            MarkdownHighlighter.highlight(field.text) +
                typed.map { MarkdownSpan(it.start, it.end, MarkdownStyle.TAG, it.tag) }
        }
        // The word under the cursor is not a tag until it is finished, unless it
        // was one already.
        val isTyping = isFocused && WindowInsets.isImeVisible && field.selection.collapsed
        val caret = if (isTyping) field.selection.start else null
        val finished = InlineTags.unique(
            typed.filter { found ->
                caret == null || caret <= found.start || caret > found.end ||
                    typedTags.any { InlineTags.same(it, found.tag) }
            }.map { it.tag },
        )
        SideEffect { if (finished != typedTags) typedTags = finished }
        val listedTags = remember(header) { NoteTags.listed(header) }
        val tags = InlineTags.unique(listedTags + finished)
        val found = remember(field.text) { Blocks.find(field.text) }
        val codeBlocks = remember(field.text) { Blocks.code(field.text) }
        // The lines being typed on, which keep their formatting characters.
        val revealed = if (isFocused) selectedLines(field.text, field.selection) else null
        // A table shows as a table until the cursor goes into it.
        val blocks = remember(found, revealed) {
            found.filter { revealed == null || revealed.last < it.start || revealed.first > it.end }
        }
        val spans = remember(styles, blocks) { styles.outside(blocks) }
        // The tag row goes under the title where the note starts with one, and
        // otherwise above the text.
        val tagPlace = if (tags.isEmpty()) {
            null
        } else {
            tagRowPlace(field.text) { NoteListText.isTitleHeading(it, title) }
        }
        var tagRowHeight by remember { mutableIntStateOf(0) }
        val shown = remember(spans, blocks, tagPlace) { shownText(spans, blocks, tagPlace) }
        // How tall each block came out when drawn, by the text it was drawn from.
        val blockHeights = remember { mutableStateMapOf<String, Int>() }
        fun blockKey(block: Block) = field.text.substring(block.start, block.end)
        val density = LocalDensity.current
        // Pictures read so far, by the path the note gives.
        val pictures = remember(noteId) { mutableStateMapOf<String, Picture>() }
        // Tables are sized off the main thread as soon as the note's width is
        // known. A page that changed height under a swipe would jump.
        var noteWidth by remember { mutableIntStateOf(0) }
        val tableStyles = tableStyles()
        val fonts = LocalFontFamilyResolver.current
        val direction = LocalLayoutDirection.current
        val tableSizes = remember(colors, tableStyles, density, noteWidth) { mutableStateMapOf<String, TableSize>() }
        val tables = blocks.filterIsInstance<TableBlock>().associateBy(::blockKey)
        LaunchedEffect(tableSizes, tables.keys) {
            if (noteWidth == 0) return@LaunchedEffect
            val missing = tables.filterKeys { it !in tableSizes }
            // All handed over together, so the note is laid out once.
            tableSizes.putAll(
                withContext(Dispatchers.Default) {
                    val measurer = TextMeasurer(fonts, density, direction, cacheSize = 0)
                    missing.mapValues { measureTable(it.value, colors, tableStyles, measurer, density, noteWidth) }
                },
            )
        }
        val collapsed = blocks.map { block ->
            val height = when (block) {
                // The guess lasts only until the table is sized.
                is TableBlock -> tableSizes[blockKey(block)]?.height
                    ?: with(density) { (44 * block.rows.size).dp.roundToPx() }
                is ImageBlock -> blockHeights[blockKey(block)] ?: with(density) { 196.dp.roundToPx() }
            }
            Collapsed(block, with(density) { height.toSp() })
        }
        val tagSpace = tagPlace?.let { at ->
            val height = if (tagRowHeight > 0) tagRowHeight else with(density) { 40.dp.roundToPx() }
            TagRowSpace(at, with(density) { height.toSp() })
        }
        val markdown = remember(colors, spans, revealed, collapsed, tagSpace) {
            MarkdownTransformation(colors, spans, revealed, collapsed, tagSpace)
        }
        val keyboard = LocalSoftwareKeyboardController.current
        val tagRow: @Composable (Modifier) -> Unit = { place ->
            NoteTagRow(
                tags = tags,
                onTap = { tag -> scope.launch { if (saveBeforeLeaving()) onShowTag(tag) } },
                onHold = { heldTag = it },
                onAdd = {
                    keyboard?.hide()
                    isChoosingTags = true
                },
                modifier = place,
            )
        }
        val editorFocus = remember { FocusRequester() }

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
                // itself, so do it while the note is being written in: when the
                // cursor moves, the text changes or the keyboard takes room.
                // Never for a reader, whom it would pull back to the cursor
                // whenever the page changed shape.
                var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                var visibleHeight by remember { mutableIntStateOf(0) }
                var followsCursor by remember { mutableStateOf(false) }
                val cursor = remember { BringIntoViewRequester() }
                val scroll = rememberScrollState()
                // Scrolling by hand lets go of the cursor until it next moves.
                LaunchedEffect(scroll) {
                    scroll.interactionSource.interactions.collect {
                        if (it is DragInteraction.Start) followsCursor = false
                    }
                }
                LaunchedEffect(field.selection, textLayout, visibleHeight, followsCursor) {
                    if (!followsCursor) return@LaunchedEffect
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
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged {
                                if (it.height < visibleHeight && isFocused) followsCursor = true
                                visibleHeight = it.height
                                noteWidth = it.width
                            }
                            .verticalScroll(scroll),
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
                        if (tags.isNotEmpty() && tagPlace == null) tagRow(Modifier)
                        val globe = painterResource(R.drawable.ic_globe)
                        val currentSpans by rememberUpdatedState(spans)
                        val currentShown by rememberUpdatedState(shown)
                        CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                            Box {
                            BasicTextField(
                                value = field,
                                onValueChange = {
                                    if (it.text != field.text || it.selection != field.selection) followsCursor = true
                                    field = it
                                },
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
                                    // A tap on a link follows it; holding it puts
                                    // the cursor there, to change it.
                                    .openLinksOnTap(
                                        linkAt = { position ->
                                            textLayout?.let { linkUnder(it, currentSpans, currentShown, position) }
                                        },
                                        open = ::openSpan,
                                        hold = { position ->
                                            textLayout?.let { layout ->
                                                val at = currentShown.original(layout.getOffsetForPosition(position))
                                                field = field.copy(
                                                    selection = TextRange(at.coerceIn(0, field.text.length)),
                                                )
                                                followsCursor = true
                                                editorFocus.requestFocus()
                                                keyboard?.show()
                                            }
                                        },
                                    ),
                            )
                            textLayout?.let { layout ->
                                tagPlace?.let { place ->
                                    val at = shown.character(place) - 1
                                    // The layout can be a frame behind the text.
                                    if (at in 0 until layout.layoutInput.text.length) {
                                        val top = layout.getLineTop(layout.getLineForOffset(at)).roundToInt()
                                        tagRow(
                                            Modifier
                                                .offset { IntOffset(0, top) }
                                                .wrapContentHeight(Alignment.Top, unbounded = true)
                                                .onSizeChanged { tagRowHeight = it.height },
                                        )
                                    }
                                }
                                CopyButtons(layout, shown, codeBlocks)
                                BlocksOverText(
                                    layout = layout,
                                    shown = shown,
                                    blocks = blocks,
                                    scroll = scroll,
                                    // A table's height is already known.
                                    onHeight = { block, height ->
                                        if (block is ImageBlock) blockHeights[blockKey(block)] = height
                                    },
                                ) { block ->
                                    // Goes into the block's text, where it can be changed.
                                    val edit = { at: Int ->
                                        field = field.copy(selection = TextRange(at.coerceIn(0, field.text.length)))
                                        followsCursor = true
                                        editorFocus.requestFocus()
                                        keyboard?.show()
                                        Unit
                                    }
                                    when (block) {
                                        is TableBlock -> tableSizes[blockKey(block)]?.let {
                                            TableView(block, it, edit, ::openSpan)
                                        }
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
                    NoteScrollbar(
                        scroll = scroll,
                        onGrab = { followsCursor = false },
                        // In the margin, at the very edge of the screen.
                        modifier = Modifier.align(Alignment.TopEnd).offset(x = 20.dp),
                    )
                }

                if (vaultId.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { showLinkedFrom = true }) { Text("Linked from") }
                    }
                }
            }
        }
    }

    if (isChoosingTags) {
        TagSheet(
            title = title,
            allTags = allTags,
            noteTags = InlineTags.unique(NoteTags.listed(header) + InlineTags.find(field.text).map { it.tag }),
            onToggle = ::toggleTag,
            onDismiss = { isChoosingTags = false },
        )
    }

    heldTag?.let { tag ->
        TagActionsDialog(
            tag = tag,
            count = heldCount,
            onRename = { to -> changeEverywhere { repository.renameTag(vaultId, tag, to) } },
            onDelete = { changeEverywhere { repository.deleteTag(vaultId, tag) } },
            onDismiss = { heldTag = null },
        )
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
