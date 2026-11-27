package io.github.brealorg.subshell.shortcuts

import android.app.Activity
import android.os.Bundle
import io.github.brealorg.subshell.externalLaunchForward

/**
 * LINKAUDIT01_A_SHORTCUT_REACHES_THE_RUNNING_SUBSHELL_V1 (code review 2026-11-24): launcher
 * shortcuts named MainActivity directly, so they skipped the forward into Subshell's own task
 * (OCB-577); the launcher's NEW_TASK (and on some launchers CLEAR_TASK) could start a second
 * MainActivity or clear the running one. They land here (no UI, no history) and are forwarded
 * like links and shares. Not ExternalLaunchActivity: that one is switched off while the browser
 * has a Reddit page (#308), which would stop the shortcuts too.
 */
class LauncherShortcutLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent?.let { source ->
            runCatching { startActivity(externalLaunchForward(this, source)) }
        }
        finish()
    }
}
