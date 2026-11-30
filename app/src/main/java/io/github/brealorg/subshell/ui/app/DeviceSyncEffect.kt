package io.github.brealorg.subshell.ui.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.applock.LocalAppLocked
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.backup.sync.DeviceSyncPlan
import io.github.brealorg.subshell.backup.sync.SyncModule
import io.github.brealorg.subshell.backup.sync.syncItemsOf
import io.github.brealorg.subshell.ui.SubshellState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// SYNC01_DEVICES_KEEP_IN_STEP_THROUGH_THE_BACKUP_FOLDER_V1: when sync is on and a folder is
// chosen, the lists sync at start, on every return to the app, and a few seconds after one of
// them changes. A first sync waits for the reader's yes. Before a sync changes anything here,
// a safety backup is saved; a change made while the sync was working skips that round.

private const val SYNC_AFTER_CHANGE_DELAY_MILLIS = 5_000L

internal val deviceSyncLabel: String
    get() = android.os.Build.MODEL.orEmpty().ifBlank { android.os.Build.DEVICE.orEmpty() }

@Composable
internal fun DeviceSyncEffect(state: SubshellState, backupRepository: SettingsBackupRepository) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val safetyName = stringResource(R.string.sync_safety_name)

    // SYNC02_SYNC_WATCHES_ONLY_ITS_LISTS_V1: with sync off nothing is watched; switching it on or
    // off asks for a round (requests) or ends one (rounds), which reads the switch again.
    val enabled by produceState(backupRepository.deviceSyncEnabled(), backupRepository, state.deviceSyncRequests, state.deviceSyncRounds) {
        value = backupRepository.deviceSyncEnabled()
    }

    LaunchedEffect(state, backupRepository, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            syncDevicesOnce(state, backupRepository, safetyName)
            snapshotFlow { state.deviceSyncRequests }.drop(1).collectLatest {
                syncDevicesOnce(state, backupRepository, safetyName)
            }
        }
    }
    if (enabled) {
        LaunchedEffect(state, backupRepository, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                snapshotFlow { syncItemsOf(state.captureSyncableLists(), SyncModule.entries.toSet()) }
                    .drop(1)
                    .distinctUntilChanged()
                    .collectLatest {
                        delay(SYNC_AFTER_CHANGE_DELAY_MILLIS)
                        syncDevicesOnce(state, backupRepository, safetyName)
                    }
            }
        }
    }

    // APPLOCKAUDIT01_THE_FIRST_SYNC_QUESTION_WAITS_FOR_THE_UNLOCK_V1 (code review 2026-11-25): it
    // opened over the app lock (MED6 keeps the other self-opened dialogs back), showed the counts,
    // and Sync or Not now worked without an unlock. The plan waits until the app is unlocked.
    val appLocked = LocalAppLocked.current
    state.pendingDeviceSyncPlan?.takeUnless { appLocked }?.let { plan ->
        FirstDeviceSyncDialog(
            plan = plan,
            onSync = {
                state.pendingDeviceSyncPlan = null
                scope.launch {
                    // SYNC02: a plan that went stale while the dialog was open is planned again.
                    if (!applyDeviceSync(state, backupRepository, plan, safetyName)) state.deviceSyncRequests += 1
                }
            },
            onNotNow = {
                state.pendingDeviceSyncPlan = null
                backupRepository.setDeviceSyncEnabled(false)
                // SYNC02_NOT_NOW_TURNS_THE_SWITCH_OFF_ON_SCREEN_V1: the backup screen reads it again.
                state.deviceSyncRounds += 1
            },
        )
    }
}

internal suspend fun syncDevicesOnce(state: SubshellState, repository: SettingsBackupRepository, safetyName: String) {
    if (!repository.deviceSyncEnabled() || state.pendingDeviceSyncPlan != null) return
    val current = state.capturePortableBackupState()
    val plan = try {
        withContext(Dispatchers.IO) { repository.prepareDeviceSync(current) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null // best effort, as the automatic backup: the next round tries again
    } ?: return
    when {
        !plan.lists.changesSomething -> commit(state, repository, plan)
        plan.firstSync -> state.pendingDeviceSyncPlan = plan
        else -> applyDeviceSync(state, repository, plan, safetyName)
    }
}

/** Applies [plan] here and writes this device's file; false when nothing was applied. */
internal suspend fun applyDeviceSync(
    state: SubshellState,
    repository: SettingsBackupRepository,
    plan: DeviceSyncPlan,
    safetyName: String,
): Boolean {
    val modules = SyncModule.entries.toSet()
    // A change made here while the sync read the folder: skip, the next round sees it.
    if (syncItemsOf(state.captureSyncableLists(), modules) != syncItemsOf(plan.current, modules)) return false
    try {
        withContext(Dispatchers.IO) { repository.saveSyncSafetySnapshot(safetyName, plan.current) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        return false // no safety backup, no change
    }
    val lists = plan.lists
    // SYNC02_A_SYNC_CHANGES_ONLY_THE_LISTS_V1: read and checked on Main, written on IO, then shown.
    try {
        val prepared = state.prepareBackupRestore(
            settings = state.captureSettings(),
            joinedCommunityIdsByAccount = null,
            favoriteCommunityNamesByAccount = lists.favoriteCommunityNamesByAccount,
            favoriteCustomFeedPathsByAccount = lists.favoriteCustomFeedPathsByAccount,
            hiddenCommunityNamesByAccount = lists.hiddenCommunityNamesByAccount,
            communityMutesByAccount = lists.communityMutesByAccount,
            moderatorSavedResponses = lists.moderatorSavedResponses,
            userTagsByAccount = lists.userTagsByAccount,
            savedSearchesByAccount = lists.savedSearchesByAccount,
            // NOTIFAUDIT01_A_SYNC_KEEPS_THIS_DEVICES_WATCHES_FIRST_V1
            watchedCommunityNamesByAccount = lists.watchedCommunityNamesByAccount?.let { merged ->
                io.github.brealorg.subshell.communityposts.limitWatchedCommunityNamesKeepingCurrent(
                    merged = merged,
                    current = state.captureWatchedCommunityNamesByAccount(),
                )
            },
        )
        withContext(Dispatchers.IO) { state.persistBackupRestore(prepared) }
        state.applySyncedLists(prepared)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        return false // nothing applied; the next round tries again
    }
    commit(state, repository, plan)
    return true
}

private suspend fun commit(state: SubshellState, repository: SettingsBackupRepository, plan: DeviceSyncPlan) {
    // SYNC02_AN_UNWRITTEN_ROUND_IS_REMEMBERED_V1: the lists are applied, so the file is written even
    // when the round is cancelled now; a failed write is remembered by the repository.
    withContext(NonCancellable) {
        try {
            withContext(Dispatchers.IO) { repository.commitDeviceSync(plan, deviceSyncLabel) }
        } catch (_: Exception) {
            // The folder may be gone for a moment; the next round plans from what was applied.
        }
        // SYNC02_THE_DEVICE_LIST_IS_READ_AGAIN_AFTER_EVERY_ROUND_V1
        state.deviceSyncRounds += 1
    }
}

@Composable
private fun moduleLabel(module: SyncModule): String = stringResource(
    when (module) {
        SyncModule.HIDDEN_COMMUNITIES -> R.string.all_hidden_communities
        SyncModule.COMMUNITY_MUTES -> R.string.all_muted_communities
        SyncModule.FAVORITE_COMMUNITIES -> R.string.scr_favorite_communities
        SyncModule.FAVORITE_CUSTOM_FEEDS -> R.string.scr_favorite_custom_feeds
        SyncModule.WATCHED_COMMUNITIES -> R.string.scr_new_post_notifications
        SyncModule.USER_TAGS -> R.string.all_private_notes_tags
        SyncModule.SAVED_SEARCHES -> R.string.all_saved_searches
        SyncModule.MODERATOR_RESPONSES -> R.string.all_saved_moderator_responses
    },
)

@Composable
internal fun FirstDeviceSyncDialog(plan: DeviceSyncPlan, onSync: () -> Unit, onNotNow: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNotNow,
        title = { Text(stringResource(R.string.sync_first_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.sync_first_text))
                plan.counts.forEach { (module, count) ->
                    Text(stringResource(R.string.sync_count_line, moduleLabel(module), count.added, count.removed, count.changed))
                }
            }
        },
        confirmButton = { TextButton(onClick = onSync) { Text(stringResource(R.string.sync_apply)) } },
        dismissButton = { TextButton(onClick = onNotNow) { Text(stringResource(R.string.sync_not_now)) } },
    )
}
