package com.rushi.wrriter.ui.sidebar

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rushi.wrriter.R
import com.rushi.wrriter.data.VaultRepository
import com.rushi.wrriter.domain.FolderNode
import com.rushi.wrriter.domain.FolderTree
import com.rushi.wrriter.domain.Vault
import com.rushi.wrriter.quicknote.QuickNotePrefs
import com.rushi.wrriter.quicknote.QuickNoteService
import com.rushi.wrriter.ui.notelist.SectionLabel
import com.rushi.wrriter.ui.theme.WrriterTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The desktop's first pane, as a drawer: the folder tree, with the vault button
 * at the bottom. [tree] is null until the vault has been read.
 */
@Composable
fun Sidebar(
    vaultId: String,
    folderId: String?,
    tree: FolderNode?,
    expanded: Set<String>,
    onToggle: (String) -> Unit,
    repository: VaultRepository,
    onOpenFolder: (String?) -> Unit,
    onNewFolder: () -> Unit,
    onSwitchVault: (String) -> Unit,
) {
    ModalDrawerSheet(
        modifier = Modifier.width(300.dp).fillMaxHeight(),
        drawerShape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp),
        drawerContainerColor = WrriterTheme.colors.side,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = WrriterTheme.spacing.s2),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel("Folders", Modifier.padding(bottom = WrriterTheme.spacing.s2))
            IconButton(onClick = onNewFolder) {
                Icon(
                    painterResource(R.drawable.ic_folder_plus),
                    contentDescription = "New folder",
                    tint = WrriterTheme.colors.tx2,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        LazyColumn(modifier = Modifier.weight(1f).padding(horizontal = WrriterTheme.spacing.s2)) {
            // The vault's top folder.
            item(key = "top") {
                TreeRow(
                    name = "Notes",
                    icon = R.drawable.ic_notes,
                    count = tree?.let(FolderTree::allNotes),
                    selected = folderId == null,
                    onClick = { onOpenFolder(null) },
                )
            }
            val rows = tree?.let { FolderTree.visibleRows(it, expanded) }.orEmpty()
            items(rows, key = { it.folder.id.orEmpty() }) { (folder, depth) ->
                val id = folder.id.orEmpty()
                val isOpen = id in expanded
                val selected = id == folderId
                TreeRow(
                    name = folder.name,
                    icon = if (isOpen || selected) R.drawable.ic_folder_open_tinted else R.drawable.ic_folder_tinted,
                    count = folder.noteCount,
                    selected = selected,
                    depth = depth,
                    onClick = { onOpenFolder(id) },
                    isExpanded = isOpen,
                    onToggle = if (folder.children.isEmpty()) null else ({ onToggle(id) }),
                )
            }
        }
        HorizontalDivider(color = WrriterTheme.colors.line)
        QuickNoteSwitch()
        VaultButton(vaultId = vaultId, repository = repository, onSwitchVault = onSwitchVault)
    }
}

/** Turns the floating quick note button on and off. */
@Composable
private fun QuickNoteSwitch() {
    val context = LocalContext.current
    val prefs = remember { QuickNotePrefs(context) }
    var isOn by remember { mutableStateOf(prefs.isEnabled && Settings.canDrawOverlays(context)) }

    fun set(on: Boolean) {
        prefs.isEnabled = on
        isOn = on
        if (on) QuickNoteService.startIfEnabled(context) else QuickNoteService.stop(context)
    }

    // Android only lets the user allow drawing over other apps, on its own screen.
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(context)) set(true)
    }
    fun toggle(on: Boolean) {
        if (on && !Settings.canDrawOverlays(context)) {
            askPermission.launch(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
            )
        } else {
            set(on)
        }
    }

    Row(
        modifier = Modifier
            .padding(horizontal = WrriterTheme.spacing.s2)
            .fillMaxWidth()
            .clip(WrriterTheme.radii.small)
            .toggleable(value = isOn, role = Role.Switch, onValueChange = ::toggle)
            .heightIn(min = 48.dp)
            .padding(horizontal = WrriterTheme.spacing.s2),
        horizontalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_compose),
            contentDescription = null,
            tint = WrriterTheme.colors.tx2,
            modifier = Modifier.size(20.dp),
        )
        Text(
            "Quick note button",
            style = WrriterTheme.textStyles.ui,
            color = WrriterTheme.colors.tx,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = isOn, onCheckedChange = null)
    }
}

@Composable
private fun TreeRow(
    name: String,
    icon: Int,
    count: Int?,
    selected: Boolean,
    onClick: () -> Unit,
    depth: Int = 0,
    isExpanded: Boolean = false,
    onToggle: (() -> Unit)? = null,
) {
    val colors = WrriterTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = WrriterTheme.spacing.s5 * depth)
            .clip(WrriterTheme.radii.small)
            .background(if (selected) colors.pickFolder else Color.Transparent)
            .clickable(onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = WrriterTheme.spacing.s2),
        horizontalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = if (selected) colors.onPick else colors.fold,
            modifier = Modifier.size(20.dp),
        )
        Text(
            name,
            style = WrriterTheme.textStyles.ui.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) colors.onPick else colors.tx,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // The desktop opens a folder by its icon; a finger needs its own button.
        if (onToggle != null) {
            Box(
                modifier = Modifier.size(40.dp).clip(WrriterTheme.radii.full).clickable(onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (isExpanded) R.drawable.ic_chevron_down else R.drawable.ic_chevron_right),
                    contentDescription = if (isExpanded) "Hide folders in $name" else "Show folders in $name",
                    tint = if (selected) colors.onPick2 else colors.tx3,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Text(
            count?.toString().orEmpty(),
            style = WrriterTheme.textStyles.small,
            color = if (selected) colors.onPick2 else colors.tx3,
        )
    }
}

/** The open vault's name; tapping it lists the others above, as on the desktop. */
@Composable
private fun VaultButton(vaultId: String, repository: VaultRepository, onSwitchVault: (String) -> Unit) {
    val vaults by repository.observeVaults().collectAsState(initial = emptyList())
    var menuOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                val vault = withContext(Dispatchers.IO) { repository.addVault(uri) }
                onSwitchVault(vault.id)
            }
        }
    }
    val index = vaults.indexOfFirst { it.id == vaultId }

    Box(modifier = Modifier.padding(WrriterTheme.spacing.s2)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(WrriterTheme.radii.small)
                .clickable(onClickLabel = "Switch vault") { menuOpen = true }
                .heightIn(min = 48.dp)
                .padding(horizontal = WrriterTheme.spacing.s2),
            horizontalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val current = vaults.getOrNull(index)
            if (current != null) VaultCircle(current, index)
            Text(
                current?.name.orEmpty(),
                style = WrriterTheme.textStyles.ui.copy(fontWeight = FontWeight.SemiBold),
                color = WrriterTheme.colors.tx,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painterResource(R.drawable.ic_chevrons_up_down),
                contentDescription = null,
                tint = WrriterTheme.colors.tx3,
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            modifier = Modifier.width(268.dp),
            shape = WrriterTheme.radii.large,
            containerColor = WrriterTheme.colors.popover,
            border = BorderStroke(1.dp, WrriterTheme.colors.line),
        ) {
            SectionLabel("Vaults", Modifier.padding(bottom = WrriterTheme.spacing.s2))
            vaults.forEachIndexed { i, vault ->
                VaultMenuItem(
                    name = vault.name,
                    leading = { VaultCircle(vault, i) },
                    current = vault.id == vaultId,
                    onClick = {
                        menuOpen = false
                        if (vault.id != vaultId) onSwitchVault(vault.id)
                    },
                )
            }
            HorizontalDivider(color = WrriterTheme.colors.line, modifier = Modifier.padding(WrriterTheme.spacing.s2))
            VaultMenuItem(
                name = "Add vault",
                leading = {
                    Box(
                        modifier = Modifier.size(24.dp).background(WrriterTheme.colors.tile, WrriterTheme.radii.full),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = WrriterTheme.colors.tx2, modifier = Modifier.size(16.dp))
                    }
                },
                onClick = {
                    menuOpen = false
                    pickFolder.launch(null)
                },
            )
        }
    }
}

@Composable
private fun VaultMenuItem(
    name: String,
    leading: @Composable () -> Unit,
    onClick: () -> Unit,
    current: Boolean = false,
) {
    val check: @Composable () -> Unit = {
        Icon(
            painterResource(R.drawable.ic_check),
            contentDescription = "Open now",
            tint = WrriterTheme.colors.tx,
            modifier = Modifier.size(16.dp),
        )
    }
    DropdownMenuItem(
        text = {
            Text(
                name,
                style = WrriterTheme.textStyles.ui.copy(fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal),
                color = WrriterTheme.colors.tx,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = leading,
        trailingIcon = if (current) check else null,
        onClick = onClick,
        modifier = Modifier.padding(horizontal = WrriterTheme.spacing.s2).clip(WrriterTheme.radii.small),
    )
}

/** A vault's first letter in one of the desktop's two vault colours, taking turns. */
@Composable
private fun VaultCircle(vault: Vault, index: Int) {
    val color = if (index % 2 == 0) WrriterTheme.colors.vaultPersonal else WrriterTheme.colors.vaultWork
    Box(
        modifier = Modifier.size(24.dp).background(color, WrriterTheme.radii.full),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            vault.name.take(1).uppercase(),
            style = WrriterTheme.textStyles.small.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
        )
    }
}
