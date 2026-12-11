package com.rushi.wrriter.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.rushi.wrriter.data.VaultRepository
import com.rushi.wrriter.ui.editor.EditorScreen
import com.rushi.wrriter.ui.notelist.NoteListScreen
import com.rushi.wrriter.ui.vault.VaultListScreen

@Composable
fun WrriterNavHost(
    repository: VaultRepository,
    navController: NavHostController = rememberNavController(),
) {
    NavHost(navController = navController, startDestination = WrriterDestination.VaultList.route) {
        composable(WrriterDestination.VaultList.route) {
            VaultListScreen(
                repository = repository,
                onOpenVault = { vault ->
                    navController.navigate(WrriterDestination.NoteList(vault.id).route)
                },
            )
        }

        composable(WrriterDestination.NoteList.ROUTE_PATTERN) { backStackEntry ->
            val vaultId = backStackEntry.arguments
                ?.getString(WrriterDestination.NoteList.ARG_VAULT_ID)
                .orEmpty()

            NoteListScreen(
                vaultId = vaultId,
                repository = repository,
                onOpenNote = { note ->
                    navController.navigate(WrriterDestination.Editor(note.id).route)
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(WrriterDestination.Editor.ROUTE_PATTERN) { backStackEntry ->
            val noteId = backStackEntry.arguments
                ?.getString(WrriterDestination.Editor.ARG_NOTE_ID)
                .orEmpty()

            EditorScreen(
                noteId = noteId,
                repository = repository,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
