package io.github.brealorg.subshell.widget

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * OFFLINEAUDIT01 (code review of the widgets, 2026-11-26): a running widget reads its data again, a
 * community called r/home has its own row, the account is
 * read once per refresh and a cancelled read stays cancelled.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class OfflineAudit01WidgetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    // OFFLINEAUDIT01_A_RUNNING_WIDGET_READS_ITS_DATA_AGAIN_V1: the session is still running when the
    // app lock starts hiding content.
    @Test
    fun aRunningWidgetReadsItsDataAgainOnARefresh() {
        val revision = MutableStateFlow(7L)
        var stored = "u/sender: a private message"
        var reads = 0
        composeRule.setContent {
            val shown = rememberWidgetData("u/sender: a private message", 7L, revision) {
                reads += 1
                stored
            }
            Text(shown)
        }
        composeRule.onNodeWithText("u/sender: a private message").assertExists()
        assertEquals("the first draw is not read twice", 0, reads)

        stored = "subshell is locked"
        composeRule.runOnIdle { revision.value = 8L }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("subshell is locked").assertExists()
        composeRule.onNodeWithText("u/sender: a private message").assertDoesNotExist()
    }

    // OFFLINEAUDIT01_A_COMMUNITY_CALLED_HOME_HAS_ITS_OWN_KEY_V1
    @Test
    fun aJoinedCommunityCalledHomeIsOfferedBesideHome() {
        composeRule.setContent {
            SubshellTheme {
                PostsWidgetSourcePicker(PostsWidgetSource.Home, communities = listOf("Home", "norge"), onPick = {})
            }
        }

        composeRule.onNodeWithText("r/Home").assertExists()
        composeRule.onNodeWithText("Home").assertExists()
    }

    // OFFLINEAUDIT01_THE_ACCOUNT_IS_READ_ONCE_PER_REFRESH_V1: an Inbox and two Posts widgets drawn
    // in one refresh.
    @Test
    fun oneRefreshReadsTheAccountOnce() = runBlocking {
        SubshellWidgetData.forgetAccountForTest()
        var reads = 0
        val read: suspend () -> String? = { reads += 1; null }

        repeat(3) { assertNull(SubshellWidgetData.activeAccount(revision = 4L, read = read)) }
        assertEquals(1, reads)

        SubshellWidgetData.activeAccount(revision = 5L, read = read)
        assertEquals(2, reads)
        SubshellWidgetData.forgetAccountForTest()
    }

    // OFFLINEAUDIT01_THE_PICKER_READS_OFF_THE_MAIN_THREAD_V1: the picker's composition calls it on Main.
    @Test
    fun thePickerReadsTheSealedHiddenListOffTheCallingThread() = runBlocking {
        val caller = Thread.currentThread()
        val readOn = mutableListOf<Thread>()

        SubshellWidgetData.joinedCommunities(
            context,
            account = { "reddit:redreader_compatibility:t2_reader" },
            hiddenNames = { synchronized(readOn) { readOn += Thread.currentThread() }; emptySet() },
        )

        assertTrue("read on ${readOn.map { it.name }}", readOn.isNotEmpty() && readOn.none { it === caller })
    }

    // OFFLINEAUDIT01_A_WIDGET_READ_LETS_CANCELLATION_THROUGH_V1
    @Test
    fun aCancelledReadStaysCancelledAndAFailedOneIsNothing() {
        assertNull(widgetReadOrNull<String> { throw IllegalStateException("cache") })
        try {
            widgetReadOrNull<String> { throw CancellationException("gone") }
            fail("the cancellation goes on")
        } catch (_: CancellationException) {
        }
    }
}
