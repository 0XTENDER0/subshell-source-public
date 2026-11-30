package io.github.brealorg.subshell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import io.github.brealorg.subshell.shortcuts.LauncherShortcutTarget
import io.github.brealorg.subshell.ui.RedditIntentLaunch

/**
 * LINKAUDIT01_A_PENDING_LINK_SURVIVES_A_RECREATION_V1 (code review 2026-11-24): the Reddit link
 * and the launcher shortcut MainActivity has taken but not yet opened. They outlive an activity
 * recreation (night mode, language, font scale) as the share import does (OCB-393).
 */
internal class PendingLaunchViewModel : ViewModel() {
    var redditIntentLaunch by mutableStateOf<RedditIntentLaunch?>(null)
    var launcherShortcutTarget by mutableStateOf<LauncherShortcutTarget?>(null)
}
