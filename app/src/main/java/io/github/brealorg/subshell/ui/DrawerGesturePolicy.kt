package io.github.brealorg.subshell.ui

import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect

// ISSUE23_DRAWER_DISMISS_OWNERSHIP_V1
/**
 * Whether the navigation drawer may be operated by gestures.
 *
 * Material 3 ties three things to `gesturesEnabled`: the drag gesture, the
 * scrim tap, and nothing else (Back lives in `ModalDrawerSheet(drawerState)`).
 * ISSUE16 gave configurable row swipes ownership of horizontal drag, which
 * must only remove the drawer's drag-to-open: while the drawer is open the
 * content sits under the scrim and cannot be swiped, so scrim tap and
 * drag-to-close keep working. Contextual routes never expose the drawer.
 */
internal fun drawerGesturesEnabled(
    inContext: Boolean,
    swipeActionsEnabled: Boolean,
    drawerOpen: Boolean,
): Boolean =
    // NAVAUDIT01_AN_OPEN_DRAWER_CAN_ALWAYS_BE_CLOSED_V1 (code review 2026-11-29): a drawer still
    // open when a link or notification pushes a page keeps its scrim tap and drag-to-close.
    drawerOpen || (!inContext && !swipeActionsEnabled)
