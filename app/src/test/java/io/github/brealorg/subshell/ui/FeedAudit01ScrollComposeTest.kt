package io.github.brealorg.subshell.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * FEEDAUDIT01_A_RESTORE_WHOSE_ROW_IS_GONE_STILL_SETTLES_V1 (code review of feeds and their cache,
 * 2026-11-23): when the saved row was gone (hidden, removed, filtered) the restore never counted
 * as done; every later change of the list put the reader back on the saved index, and a scroll
 * to the top was undone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class FeedAudit01ScrollComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val scrollKey = youFeedScrollKey(0)
    private fun keys(range: IntRange) = range.map { index -> "item-$index" }

    @Test
    fun aScrollToTheTopStaysWhenTheSavedRowIsGone() {
        val state = SubshellState(initialCommentActionPlacement = CommentActionPlacement.RIGHT)
        // The saved row was hidden since; the list no longer has it.
        state.updateFeedScrollAnchor(scrollKey, itemKey = "item-gone", fallbackIndex = 5, pixelOffset = 0)
        val itemKeys = mutableStateOf(keys(0 until 60))
        var listState: LazyListState? = null
        composeRule.setContent {
            val keysNow = itemKeys.value
            val list = rememberFeedScrollState(state = state, scrollKey = scrollKey, itemKeys = keysNow)
            listState = list
            LazyColumn(modifier = Modifier.fillMaxSize().testTag("feed"), state = list) {
                items(keysNow, key = { key -> key }) { key -> Text(key, modifier = Modifier.height(80.dp)) }
            }
        }
        composeRule.waitForIdle()
        val list = requireNotNull(listState)
        assertEquals("restored to where the row was", 5, list.firstVisibleItemIndex)

        // Scroll to top (a tap on the bar, no drag).
        composeRule.runOnIdle { runBlocking { list.scrollToItem(0) } }
        composeRule.waitForIdle()
        // The next page arrives.
        itemKeys.value = keys(0 until 80)
        composeRule.waitForIdle()

        assertEquals("the reader stays at the top", 0, list.firstVisibleItemIndex)
    }
}
