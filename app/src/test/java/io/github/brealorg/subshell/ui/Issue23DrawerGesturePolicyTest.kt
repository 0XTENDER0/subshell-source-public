package io.github.brealorg.subshell.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Issue23DrawerGesturePolicyTest {
    @Test
    fun closedDrawerGivesUpDragOnlyWhileRowSwipesOwnHorizontalDrag() {
        assertTrue(drawerGesturesEnabled(inContext = false, swipeActionsEnabled = false, drawerOpen = false))
        assertFalse(drawerGesturesEnabled(inContext = false, swipeActionsEnabled = true, drawerOpen = false))
    }

    @Test
    fun openDrawerAlwaysKeepsScrimTapAndDragToCloseOutsideContext() {
        // Material 3 gates the scrim tap on gesturesEnabled; an open drawer
        // covers the rows, so there is no gesture to arbitrate against.
        assertTrue(drawerGesturesEnabled(inContext = false, swipeActionsEnabled = true, drawerOpen = true))
        assertTrue(drawerGesturesEnabled(inContext = false, swipeActionsEnabled = false, drawerOpen = true))
    }

    @Test
    fun contextualRoutesNeverOpenTheDrawerByDrag() {
        assertFalse(drawerGesturesEnabled(inContext = true, swipeActionsEnabled = false, drawerOpen = false))
        assertFalse(drawerGesturesEnabled(inContext = true, swipeActionsEnabled = true, drawerOpen = false))
    }

    @Test
    fun aDrawerLeftOpenOverAContextualRouteCanStillBeClosed() {
        // NAVAUDIT01_AN_OPEN_DRAWER_CAN_ALWAYS_BE_CLOSED_V1: a link or notification pushed a page
        // under the open drawer; its scrim tap and drag-to-close must keep working.
        assertTrue(drawerGesturesEnabled(inContext = true, swipeActionsEnabled = true, drawerOpen = true))
        assertTrue(drawerGesturesEnabled(inContext = true, swipeActionsEnabled = false, drawerOpen = true))
    }
}
