package io.github.brealorg.subshell.ui.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.ui.UiText
import io.github.brealorg.subshell.ui.error.ErrorAction
import io.github.brealorg.subshell.ui.error.ErrorActionKind
import io.github.brealorg.subshell.ui.error.ErrorPresentation
import io.github.brealorg.subshell.ui.error.ErrorPresentationKind
import io.github.brealorg.subshell.ui.error.TrayTone
import io.github.brealorg.subshell.ui.error.ViewportErrorHostState

// BACKUPPATH01_ONE_MORE_ASK_A_WEEK_AFTER_LATER_V1 (owner 2026-11-21): a week after Later on
// the backup folder question, and only while no folder is chosen, the tray asks once more.
// Shown once; device-local (the backup's own preferences, never in a backup).

internal const val BACKUP_FOLDER_NUDGE_SCOPE = "backup-folder-nudge"

internal fun backupFolderNudgePresentation(): ErrorPresentation = ErrorPresentation(
    kind = ErrorPresentationKind.DEGRADED,
    title = UiText.Resource(R.string.notice_backupnudge_title),
    message = UiText.Resource(R.string.notice_backupnudge_text),
    primaryAction = ErrorAction(ErrorActionKind.RETRY, UiText.Resource(R.string.notice_backupnudge_choose)),
    secondaryAction = ErrorAction(ErrorActionKind.DISMISS, UiText.Resource(R.string.backup_not_now)),
)

@Composable
internal fun BackupFolderNudge(
    backupRepository: SettingsBackupRepository,
    noticeHost: ViewportErrorHostState,
    onOpenBackup: () -> Unit,
) {
    LaunchedEffect(backupRepository) {
        if (!backupRepository.backupFolderNudgeDue()) return@LaunchedEffect
        backupRepository.markBackupFolderNudgeShown()
        noticeHost.present(
            scopeKey = BACKUP_FOLDER_NUDGE_SCOPE,
            presentation = backupFolderNudgePresentation(),
            failureDetails = null,
            onRetry = {
                noticeHost.clear(BACKUP_FOLDER_NUDGE_SCOPE)
                onOpenBackup()
            },
            tone = TrayTone.INFO,
        )
    }
}
