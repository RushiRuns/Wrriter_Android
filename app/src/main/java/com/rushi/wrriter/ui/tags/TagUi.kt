package com.rushi.wrriter.ui.tags

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rushi.wrriter.domain.InlineTags
import com.rushi.wrriter.ui.theme.WrriterRadii
import com.rushi.wrriter.ui.theme.WrriterTheme
import com.rushi.wrriter.ui.theme.tagColor

/** The row of tags above the list, to show only the notes with one of them. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TagStrip(
    tags: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
    onHold: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WrriterTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = WrriterTheme.spacing.s4, vertical = WrriterTheme.spacing.s1),
        horizontalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s2),
    ) {
        (listOf<String?>(null) + tags).forEach { tag ->
            val on = if (tag == null) selected == null else selected != null && InlineTags.same(selected, tag)
            Box(
                Modifier
                    .height(32.dp)
                    .clip(WrriterRadii.full)
                    .background(if (on) colors.pick else colors.tile)
                    .combinedClickable(
                        onClick = { onSelect(tag) },
                        onLongClick = tag?.let { { onHold(it) } },
                    )
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (tag == null) "All" else "#$tag",
                    style = WrriterTheme.textStyles.ui.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    color = if (on) colors.onPick else colors.tx,
                )
            }
        }
    }
}

/** A note's tags, with a "+" for another once it has one. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoteTagRow(
    tags: List<String>,
    onTap: (String) -> Unit,
    onHold: (String) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WrriterTheme.colors
    val style = WrriterTheme.textStyles.ui.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    // One line that scrolls sideways when a note has many tags.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(bottom = WrriterTheme.spacing.s2),
        horizontalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s1),
    ) {
        tags.forEach { tag ->
            Box(
                Modifier
                    .height(32.dp)
                    .clip(WrriterRadii.small)
                    .combinedClickable(onClick = { onTap(tag) }, onLongClick = { onHold(tag) })
                    .padding(horizontal = WrriterTheme.spacing.s2),
                contentAlignment = Alignment.Center,
            ) { Text("#$tag", style = style, color = colors.tagColor(tag)) }
        }
        Box(
            Modifier
                .size(32.dp)
                .clip(WrriterRadii.small)
                .clickable(onClick = onAdd)
                .semantics { contentDescription = "Add tag" },
            contentAlignment = Alignment.Center,
        ) { Text("+", style = style.copy(fontSize = 20.sp), color = colors.tx3) }
    }
}

/** Ticks tags on and off a note, or makes a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagSheet(
    title: String,
    /** Every tag in the vault. */
    allTags: List<String>,
    noteTags: List<String>,
    onToggle: (tag: String, on: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = WrriterTheme.colors
    var query by remember { mutableStateOf("") }
    val wanted = InlineTags.clean(query)
    val every = remember(allTags, noteTags) {
        InlineTags.unique(noteTags + allTags).sortedBy { it.lowercase() }
    }
    val hits = every.filter { it.contains(wanted, ignoreCase = true) }
    val isNew = wanted.isNotEmpty() && every.none { InlineTags.same(it, wanted) }

    fun create() {
        val tags = InlineTags.parse(query)
        if (tags.isEmpty()) return
        tags.forEach { onToggle(it, true) }
        query = ""
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.popover,
    ) {
        Column(Modifier.imePadding().padding(horizontal = WrriterTheme.spacing.s4)) {
            Text(
                "Tags for “$title”",
                style = WrriterTheme.textStyles.ui.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                color = colors.tx,
                modifier = Modifier.padding(bottom = WrriterTheme.spacing.s3),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Find or create a tag") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { create() }),
            )
            LazyColumn(Modifier.weight(1f, fill = false)) {
                if (isNew) {
                    item(key = "new") {
                        if (InlineTags.parse(query).isNotEmpty()) {
                            Text(
                                "+  Create #$wanted",
                                style = WrriterTheme.textStyles.ui.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.tx,
                                modifier = Modifier.fillMaxWidth().clickable { create() }.padding(vertical = 14.dp),
                            )
                        } else {
                            Text(
                                "Use letters, numbers, - _ or /",
                                style = WrriterTheme.textStyles.small,
                                color = colors.danger,
                                modifier = Modifier.padding(vertical = 14.dp),
                            )
                        }
                    }
                }
                items(hits, key = { it.lowercase() }) { tag ->
                    val on = noteTags.any { InlineTags.same(it, tag) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clickable { onToggle(tag, !on) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = on,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(checkedColor = colors.pick, checkmarkColor = colors.onPick),
                        )
                        Text(
                            "#$tag",
                            style = WrriterTheme.textStyles.ui.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.tx,
                            modifier = Modifier.padding(start = WrriterTheme.spacing.s3),
                        )
                    }
                }
            }
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                shape = WrriterRadii.small,
                modifier = Modifier.fillMaxWidth().padding(vertical = WrriterTheme.spacing.s3),
            ) { Text("Done", fontWeight = FontWeight.Bold) }
        }
    }
}

private enum class TagStep { CHOOSE, RENAME, DELETE }

/** What pressing and holding a tag offers: rename or delete it in every note. */
@Composable
fun TagActionsDialog(
    tag: String,
    /** How many notes have the tag or one inside it; null while counting. */
    count: Int?,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var step by remember(tag) { mutableStateOf(TagStep.CHOOSE) }
    // The whole name selected, so typing replaces it.
    var name by remember(tag) { mutableStateOf(TextFieldValue(tag, selection = TextRange(0, tag.length))) }
    var problem by remember(tag) { mutableStateOf<String?>(null) }
    val notes = when (count) {
        null -> "your notes"
        1 -> "1 note"
        else -> "$count notes"
    }
        fun rename() {
        val next = InlineTags.clean(name.text)
        when {
            !InlineTags.isValid(next) -> problem = "Use letters, numbers, - _ or /"
            next == tag -> onDismiss()
            else -> onRename(next)
        }
    }

    when (step) {
        TagStep.CHOOSE -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("#$tag") },
            text = { Text("On $notes.") },
            confirmButton = {
                Row {
                    TextButton(onClick = { step = TagStep.RENAME }) { Text("Rename") }
                    TextButton(onClick = { step = TagStep.DELETE }) { Text("Delete") }
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )
        TagStep.RENAME -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Rename #$tag") },
            text = {
                Column {
                    Text("Changes it on $notes.", modifier = Modifier.padding(bottom = WrriterTheme.spacing.s3))
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            problem = null
                        },
                        modifier = Modifier.focusRequester(focus),
                        singleLine = true,
                        isError = problem != null,
                        supportingText = problem?.let { message -> { Text(message) } },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { rename() }) { Text("Rename") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )
        TagStep.DELETE -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Delete #$tag?") },
            text = { Text("It comes off $notes, along with any tags inside it. Your notes stay; only the label goes.") },
            confirmButton = {
                TextButton(onClick = onDelete) { Text("Delete", color = WrriterTheme.colors.danger) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )
    }
}
