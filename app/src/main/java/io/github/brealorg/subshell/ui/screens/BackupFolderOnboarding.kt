package io.github.brealorg.subshell.ui.screens

import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.brealorg.subshell.backup.BackupFailureOperation
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.backup.SettingsSnapshot
import io.github.brealorg.subshell.backup.storedBackupFailureDetails
import io.github.brealorg.subshell.backup.toBackupFailureDetails
import io.github.brealorg.subshell.data.error.FailureDetails
import io.github.brealorg.subshell.data.error.LocalFailureKind
import io.github.brealorg.subshell.ui.error.backupErrorPresentation
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp

/**
 * STARTUP02_ONE_FOLDER_CONNECTOR_FOR_SETUP_AND_THE_QUESTION_V1: the setup page and the backup
 * folder question both choose a folder through this. It says while the first copy is being
 * tried (BACKUPPATH04 may wait up to 14 s), and keeps what the choice found across an
 * activity recreation.
 */
@Stable
internal class BackupFolderConnector internal constructor() {
    /** The first copy is being tried; the surfaces hold their buttons until it ends. */
    var working by mutableStateOf(false)
        internal set
    /** The chosen folder took its first copy. */
    var succeeded by mutableStateOf(false)
        internal set
    var importedSnapshots by mutableIntStateOf(0)
        internal set
    /** BACKUPPATH03: a backup from another phone in the chosen folder. */
    var found by mutableStateOf<SettingsSnapshot?>(null)
        internal set
    var failure by mutableStateOf<FailureDetails?>(null)
        internal set
    internal var openPicker: () -> Unit = {}

    fun choose() {
        if (!working) openPicker()
    }

    internal fun dismissFound() {
        found = null
    }

    internal companion object {
        fun saver(repository: SettingsBackupRepository): Saver<BackupFolderConnector, Any> = listSaver(
            save = { connector ->
                listOf(
                    connector.succeeded,
                    connector.importedSnapshots,
                    connector.found?.id.orEmpty(),
                    connector.failure?.localKind?.name.orEmpty(),
                    connector.failure != null,
                )
            },
            restore = { saved ->
                BackupFolderConnector().apply {
                    succeeded = saved[0] as Boolean
                    importedSnapshots = saved[1] as Int
                    val foundId = saved[2] as String
                    found = foundId.takeIf(String::isNotEmpty)?.let { id ->
                        repository.listSnapshots().firstOrNull { it.id == id }
                    }
                    if (saved[4] as Boolean) {
                        failure = storedBackupFailureDetails((saved[3] as String).ifEmpty { null })
                            ?: FailureDetails(retryable = true, localKind = LocalFailureKind.UNKNOWN)
                    }
                }
            },
        )
    }
}

@Composable
internal fun rememberBackupFolderConnector(
    repository: SettingsBackupRepository,
    onPickerCancelled: () -> Unit = {},
): BackupFolderConnector {
    val connector = rememberSaveable(repository, saver = BackupFolderConnector.saver(repository)) {
        BackupFolderConnector()
    }
    val scope = rememberCoroutineScope()
    val currentOnPickerCancelled by rememberUpdatedState(onPickerCancelled)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) {
            currentOnPickerCancelled()
            return@rememberLauncherForActivityResult
        }
        connector.working = true
        connector.failure = null
        connector.found = null
        scope.launch {
            try {
                val connection = withContext(Dispatchers.IO) { repository.connectFolder(uri) }
                if (connection.isProtected) {
                    connector.succeeded = true
                    connector.importedSnapshots = connection.importedSnapshots
                    connector.found = connection.newestFromAnotherDevice
                } else {
                    connector.succeeded = false
                    connector.failure = connection.failureDetails
                        ?: FailureDetails(retryable = true, localKind = LocalFailureKind.UNKNOWN)
                }
            } catch (cancelled: CancellationException) {
                // LOWUI6_CANCELLATION_IS_RETHROWN_V1 (OCB-173): leaving is not a folder failure.
                throw cancelled
            } catch (error: Exception) {
                connector.succeeded = false
                connector.failure = error.toBackupFailureDetails()
            } finally {
                connector.working = false
            }
        }
    }
    connector.openPicker = { launcher.launch(null) }
    return connector
}

@Composable
fun BackupFolderOnboarding(
    repository: SettingsBackupRepository,
    onVisibilityChanged: (Boolean) -> Unit = {},
    // BACKUPPATH03_A_FOUND_BACKUP_CAN_BE_RESTORED_AT_ONCE_V1
    onReviewRestore: (snapshotId: String) -> Unit = {},
) {
    // STARTUP02: kept across a recreation, so a found backup is still offered afterwards.
    var visible by rememberSaveable(repository) { mutableStateOf(repository.shouldShowFolderOnboarding()) }
    val connector = rememberBackupFolderConnector(repository) {
        repository.dismissFolderOnboarding()
        visible = false
    }

    // UPDATE01A1B1_BACKUP_ONBOARDING_VISIBILITY_OWNER_V1
    LaunchedEffect(visible) {
        onVisibilityChanged(visible)
    }
    // A folder that took its copy and held no other phone's backup ends the question.
    LaunchedEffect(connector.succeeded, connector.found, connector.working) {
        if (connector.succeeded && connector.found == null && !connector.working) visible = false
    }

    if (!visible) return
    connector.found?.let { snapshot ->
        FoundBackupDialog(
            snapshot = snapshot,
            onReview = {
                visible = false
                onReviewRestore(snapshot.id)
            },
            onNotNow = { visible = false },
        )
        return
    }
    val failurePresentation = connector.failure?.let { details ->
        backupErrorPresentation(BackupFailureOperation.CONNECT_FOLDER, details)
    }
    AlertDialog(
        onDismissRequest = {
            if (!connector.working) {
                repository.dismissFolderOnboarding()
                visible = false
            }
        },
        title = { Text(failurePresentation?.title?.asString() ?: stringResource(R.string.all_protect_your_settings)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    connector.working -> CopyingToFolder()
                    failurePresentation == null -> {
                        Text(stringResource(R.string.scr_subshell_already_keeps_automatic_settings_history))
                        // BACKUPPATH02_A_SYNCED_FOLDER_IS_NAMED_V1
                        Text(stringResource(R.string.backup_cloud_folder_hint))
                    }
                    else -> {
                        Text(failurePresentation.message.asString())
                        failurePresentation.technicalDetail?.let { Text(it) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = connector::choose, enabled = !connector.working) {
                Text(if (failurePresentation == null) stringResource(R.string.scr_choose_backup_folder) else stringResource(R.string.scr_try_again))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    repository.dismissFolderOnboarding()
                    visible = false
                },
                enabled = !connector.working,
            ) { Text(stringResource(R.string.scr_later)) }
        },
    )
}

/** STARTUP02: shown while the first copy to a chosen folder is tried. */
@Composable
internal fun CopyingToFolder() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.backup_copying_to_folder))
    }
}

/** BACKUPPATH03_A_FOUND_BACKUP_CAN_BE_RESTORED_AT_ONCE_V1: nothing is restored here; Review opens the preview. */
@Composable
internal fun FoundBackupDialog(
    snapshot: SettingsSnapshot,
    onReview: () -> Unit,
    onNotNow: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onNotNow,
        title = { Text(stringResource(R.string.backup_found_title)) },
        text = { Text(stringResource(R.string.backup_found_text, foundBackupLabel(snapshot))) },
        confirmButton = {
            TextButton(onClick = onReview) { Text(stringResource(R.string.backup_review_and_restore)) }
        },
        dismissButton = {
            TextButton(onClick = onNotNow) { Text(stringResource(R.string.backup_not_now)) }
        },
    )
}

@Composable
internal fun foundBackupLabel(snapshot: SettingsSnapshot): String {
    val date = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM)
        .format(java.util.Date(snapshot.createdAtEpochMillis))
    return snapshot.displayName().asString() + ", " + date
}
