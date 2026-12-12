package com.rushi.wrriter.ui.vault

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.rushi.wrriter.R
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
                .padding(WrriterTheme.spacing.s4),
            verticalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s2),
        ) {
            items(vaults, key = { it.id }) { vault ->
                VaultRow(vault = vault, onClick = { onOpenVault(vault) })
            }
            item(key = "add-vault") {
                AddVaultRow(onClick = { pickFolder.launch(null) })
            }
        }
    }
}

@Composable
private fun VaultRow(vault: Vault, onClick: () -> Unit) {
    Card(onClick = onClick) {
        ListItem(
            headlineContent = { Text(vault.name, style = WrriterTheme.textStyles.ui) },
            leadingContent = { Icon(painterResource(R.drawable.ic_folder), contentDescription = null, tint = WrriterTheme.colors.vaultPersonal) },
            colors = ListItemDefaults.colors(containerColor = WrriterTheme.colors.side),
        )
    }
}

@Composable
private fun AddVaultRow(onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = WrriterTheme.colors.list),
        border = BorderStroke(1.5.dp, WrriterTheme.colors.divider),
    ) {
        ListItem(
            headlineContent = { Text("Open a folder as a vault", style = WrriterTheme.textStyles.ui, color = WrriterTheme.colors.tx2) },
            leadingContent = {
                IconButton(onClick = onClick) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = WrriterTheme.colors.tx2)
                }
            },
            colors = ListItemDefaults.colors(containerColor = WrriterTheme.colors.list),
        )
    }
}
