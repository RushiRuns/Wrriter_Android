package com.rushi.wrriter.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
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

        composable(
            route = WrriterDestination.NoteList.ROUTE_PATTERN,
            arguments = listOf(
                navArgument(WrriterDestination.NoteList.ARG_FOLDER_ID) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { backStackEntry ->
            val vaultId = backStackEntry.arguments
                ?.getString(WrriterDestination.NoteList.ARG_VAULT_ID)
                .orEmpty()
            val folderId = backStackEntry.arguments
                ?.getString(WrriterDestination.NoteList.ARG_FOLDER_ID)

            NoteListScreen(
                vaultId = vaultId,
                folderId = folderId,
                repository = repository,
                onOpenFolder = { folder ->
                    navController.navigate(WrriterDestination.NoteList(vaultId, folder.id).route)
                },
                onOpenNote = { note ->
                    navController.navigate(WrriterDestination.Editor(note.id, vaultId).route)
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(
            route = WrriterDestination.Editor.ROUTE_PATTERN,
            arguments = listOf(
                navArgument(WrriterDestination.Editor.ARG_VAULT_ID) {
                    type = NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { backStackEntry ->
            val noteId = backStackEntry.arguments
                ?.getString(WrriterDestination.Editor.ARG_NOTE_ID)
                .orEmpty()
            val vaultId = backStackEntry.arguments
                ?.getString(WrriterDestination.Editor.ARG_VAULT_ID)
                .orEmpty()

            EditorScreen(
                noteId = noteId,
                vaultId = vaultId,
                repository = repository,
                onBack = { navController.popBackStack() },
                onOpenNote = { id ->
                    navController.navigate(WrriterDestination.Editor(id, vaultId).route)
                },
                onRenamed = { newNoteId ->
                    // The renamed file has a new id, so replace this screen with
                    // one for it; rotating or restoring would otherwise reopen
                    // the old, now missing, file.
                    navController.navigate(WrriterDestination.Editor(newNoteId, vaultId).route) {
                        popUpTo(WrriterDestination.Editor.ROUTE_PATTERN) { inclusive = true }
                    }
                },
            )
        }
    }
}
