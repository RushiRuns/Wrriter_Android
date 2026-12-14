package com.rushi.wrriter.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.rushi.wrriter.data.VaultRepository
import com.rushi.wrriter.domain.Place
import kotlinx.coroutines.launch
import com.rushi.wrriter.ui.editor.EditorScreen
import com.rushi.wrriter.ui.notelist.NoteListScreen
import com.rushi.wrriter.ui.vault.VaultListScreen

private const val SLIDE_MS = 260
private const val FADE_MS = 120

// Off at once and settling gently, so a screen feels quick without stopping short.
private val slide = tween<IntOffset>(SLIDE_MS, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))

@Composable
fun WrriterNavHost(
    repository: VaultRepository,
    navController: NavHostController = rememberNavController(),
) {
    // Which folders are open in the sidebar, kept while moving between screens.
    var expandedFolders by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // The tag the list of all notes is showing, if it is showing one.
    var tagFilter by rememberSaveable { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    /** Shows [vaultId]'s notes with nothing behind them. */
    fun openVault(vaultId: String) {
        navController.navigate(WrriterDestination.NoteList(vaultId).route) {
            popUpTo(navController.graph.id) { inclusive = true }
        }
    }

    /** Opens [vaultId] in the folder and note it was left in, as the desktop
     *  does, with the screens Back would go through behind them. */
    suspend fun resumeVault(vaultId: String) {
        val place = repository.placeStillThere(repository.lastPlace(vaultId))
        // Nothing below suspends, so the screens in between are never shown and
        // don't record themselves as the place.
        openVault(vaultId)
        place.folderId?.let { navController.navigate(WrriterDestination.NoteList(vaultId, it).route) }
        place.noteId?.let { navController.navigate(WrriterDestination.Editor(it, vaultId).route) }
    }

    // The app opens straight onto where it was left, with nothing to move from.
    fun AnimatedContentTransitionScope<NavBackStackEntry>.isStarting() =
        initialState.destination.route == WrriterDestination.VaultList.route

    // A note slides over what is under it. Other changes of screen only fade.
    fun AnimatedContentTransitionScope<NavBackStackEntry>.isNote(): Boolean {
        val from = initialState.destination.route == WrriterDestination.Editor.ROUTE_PATTERN
        val to = targetState.destination.route == WrriterDestination.Editor.ROUTE_PATTERN
        // A renamed note takes its own place, so it doesn't arrive again.
        val isRenamed = from && to &&
            navController.previousBackStackEntry?.destination?.route != WrriterDestination.Editor.ROUTE_PATTERN &&
            navController.currentBackStackEntry?.id == targetState.id
        return (from || to) && !isRenamed
    }

    NavHost(
        navController = navController,
        startDestination = WrriterDestination.VaultList.route,
        enterTransition = {
            when {
                isStarting() -> EnterTransition.None
                isNote() -> slideInHorizontally(slide) { it }
                else -> fadeIn(tween(FADE_MS))
            }
        },
        exitTransition = {
            when {
                isStarting() -> ExitTransition.None
                isNote() -> slideOutHorizontally(slide) { -it / 4 }
                else -> fadeOut(tween(FADE_MS))
            }
        },
        // Back runs the same movement the other way.
        popEnterTransition = {
            if (isNote()) slideInHorizontally(slide) { -it / 4 } else fadeIn(tween(FADE_MS))
        },
        popExitTransition = {
            if (isNote()) slideOutHorizontally(slide) { it } else fadeOut(tween(FADE_MS))
        },
    ) {
        composable(WrriterDestination.VaultList.route) {
            // Like the desktop, start in the vault used last. The list of
            // vaults only shows before the first one has been added.
            val startVaultId = remember { repository.startVaultId() }
            if (startVaultId != null) {
                LaunchedEffect(Unit) { resumeVault(startVaultId) }
            } else {
                VaultListScreen(repository = repository, onOpenVault = { openVault(it.id) })
            }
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

            LaunchedEffect(vaultId) {
                repository.rememberVault(vaultId)
                repository.ensureVaultMarker(vaultId)
            }
            // Being on a list means no note is open.
            LaunchedEffect(vaultId, folderId) {
                repository.rememberPlace(vaultId, Place(folderId = folderId))
            }

            NoteListScreen(
                vaultId = vaultId,
                folderId = folderId,
                repository = repository,
                expandedFolders = expandedFolders.toSet(),
                onSetExpanded = { expandedFolders = it.toList() },
                onOpenFolder = { id ->
                    // Back from a folder goes to the vault's notes, then leaves.
                    openVault(vaultId)
                    if (id != null) navController.navigate(WrriterDestination.NoteList(vaultId, id).route)
                },
                onOpenNote = { note ->
                    navController.navigate(WrriterDestination.Editor(note.id, vaultId).route)
                },
                onSwitchVault = { id ->
                    tagFilter = null
                    scope.launch { resumeVault(id) }
                },
                tagFilter = tagFilter,
                onFilter = { tagFilter = it },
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

            LaunchedEffect(noteId) {
                if (vaultId.isNotEmpty()) {
                    repository.rememberPlace(vaultId, repository.lastPlace(vaultId).copy(noteId = noteId))
                }
            }

            EditorScreen(
                noteId = noteId,
                vaultId = vaultId,
                repository = repository,
                onBack = { navController.popBackStack() },
                onShowTag = { tag ->
                    tagFilter = tag
                    openVault(vaultId)
                },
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
