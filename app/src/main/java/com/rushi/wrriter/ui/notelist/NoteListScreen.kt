package com.rushi.wrriter.ui.notelist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import com.rushi.wrriter.R
import com.rushi.wrriter.data.VaultRepository
import com.rushi.wrriter.domain.Folder
import com.rushi.wrriter.domain.Note
import com.rushi.wrriter.ui.theme.WrriterTheme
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
    val contents by remember(vaultId, folderId) { repository.observeFolder(vaultId, folderId) }
        .collectAsState(initial = null)
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (folderId == null) "Notes" else contents?.name.orEmpty(),
                        style = WrriterTheme.textStyles.h2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                scope.launch {
                    repository.createNote(vaultId, folderId)?.let(onOpenNote)
                }
            }) {
                Icon(Icons.Default.Add, contentDescription = "New note")
            }
        },
    ) { padding ->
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
                NoteRow(note = note, onClick = { onOpenNote(note) })
            }
        }
    }
}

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
private fun NoteRow(note: Note, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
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
