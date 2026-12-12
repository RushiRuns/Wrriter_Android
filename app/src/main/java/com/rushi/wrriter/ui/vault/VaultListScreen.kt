package com.rushi.wrriter.ui.vault

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rushi.wrriter.data.VaultRepository
import com.rushi.wrriter.domain.Vault
import com.rushi.wrriter.ui.theme.WrriterTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** First screen: pick a vault (a folder of markdown files). Equivalent to the
 *  desktop's vault switcher, but full-screen instead of a corner menu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultListScreen(
    repository: VaultRepository,
    onOpenVault: (Vault) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vaults by repository.observeVaults().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) { repository.addVault(uri) }
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = WrriterTheme.colors.list,
        topBar = { TopAppBar(title = { Text("Wrriter", style = WrriterTheme.textStyles.h2) }) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = WrriterTheme.spacing.s2),
            verticalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s1),
        ) {
            itemsIndexed(vaults, key = { _, vault -> vault.id }) { index, vault ->
                // The desktop's two vault circle colours, taking turns.
                val circle = if (index % 2 == 0) WrriterTheme.colors.vaultPersonal else WrriterTheme.colors.vaultWork
                VaultRow(vault = vault, circle = circle, onClick = { onOpenVault(vault) })
            }
            item(key = "add-vault") {
                AddVaultRow(onClick = { pickFolder.launch(null) })
            }
        }
    }
}

@Composable
private fun VaultRow(vault: Vault, circle: Color, onClick: () -> Unit) {
    VaultListRow(name = vault.name, color = WrriterTheme.colors.tx, onClick = onClick) {
        Box(
            modifier = Modifier.size(24.dp).background(circle, WrriterTheme.radii.full),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                vault.name.take(1).uppercase(),
                style = WrriterTheme.textStyles.small.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
        }
    }
}

@Composable
private fun AddVaultRow(onClick: () -> Unit) {
    VaultListRow(name = "Open a folder as a vault", color = WrriterTheme.colors.tx2, onClick = onClick) {
        Box(
            modifier = Modifier.size(24.dp).background(WrriterTheme.colors.tile, WrriterTheme.radii.full),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Add, contentDescription = null, tint = WrriterTheme.colors.tx2, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun VaultListRow(name: String, color: Color, onClick: () -> Unit, leading: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(WrriterTheme.radii.small)
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = WrriterTheme.spacing.s4),
        horizontalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Text(
            name,
            style = WrriterTheme.textStyles.ui.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
