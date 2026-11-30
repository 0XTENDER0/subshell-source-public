package io.github.brealorg.subshell.widget

import android.app.Activity
import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.ui.ACCOUNT_ACTION_FIELD_HIDDEN
import io.github.brealorg.subshell.ui.ACCOUNT_ACTION_FIELD_HIDE_READ
import io.github.brealorg.subshell.ui.ACCOUNT_ACTION_FIELD_READ
import io.github.brealorg.subshell.ui.ContentFilters
import io.github.brealorg.subshell.ui.FeedSource
import io.github.brealorg.subshell.ui.RedditTarget
import io.github.brealorg.subshell.ui.SubshellSettings
import io.github.brealorg.subshell.ui.theme.ThemeMode
import io.github.brealorg.subshell.ui.accountPostActionsPreferenceKey
import io.github.brealorg.subshell.ui.resolveRedditTarget
import io.github.brealorg.subshell.ui.theme.AppUiScale
import io.github.brealorg.subshell.ui.theme.ThemeColour
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** WIDGETAUDIT01 (code review of share, widgets and shortcuts, 2026-11-29). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class WidgetAudit01Test {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun post(
        id: String,
        community: String = "r/test",
        author: String = "someone",
        title: String = "Post $id",
    ) = Post(
        id = id,
        community = community,
        author = author,
        age = "1h",
        title = title,
        score = 10,
        comments = 2,
        kind = PostKind.TEXT,
        permalink = "/r/${community.removePrefix("r/")}/comments/${id.removePrefix("t3_")}/post/",
    )

    private fun shownIds(content: PostsWidgetContent): List<String> =
        (content as PostsWidgetContent.Shown).rows.map(PostsWidgetRow::id)

    @Test
    fun aFailedAccountReadIsTriedAgainAtTheNextDraw() = runBlocking {
        SubshellWidgetData.forgetAccountForTest()
        var reads = 0
        val read: suspend () -> String? = {
            reads += 1
            if (reads == 1) throw IllegalStateException("Keystore not ready") else "reddit:me"
        }

        assertNull(SubshellWidgetData.activeAccount(revision = 12L, read = read))
        assertEquals("reddit:me", SubshellWidgetData.activeAccount(revision = 12L, read = read))
        assertEquals(2, reads)
        SubshellWidgetData.forgetAccountForTest()
    }

    @Test
    fun aWidgetOfAMutedCommunityShowsItsPostsAndHomeStillLeavesItOut() {
        val muted = setOf("norge")
        val own = postsWidgetLeftOutCommunities(PostsWidgetSource("norge"), hidden = emptySet(), muted = muted)
        val home = postsWidgetLeftOutCommunities(PostsWidgetSource.Home, hidden = emptySet(), muted = muted)
        val posts = listOf(post("t3_a", community = "r/norge"))

        assertEquals(listOf("t3_a"), shownIds(postsWidgetContent("reddit:me", PostsWidgetSource("norge"), posts, false, false, own)))
        assertEquals(emptyList<String>(), shownIds(postsWidgetContent("reddit:me", PostsWidgetSource.Home, posts, false, false, home)))
        // A hidden community stays out of its own widget (hidden communities are private).
        assertEquals(setOf("norge"), postsWidgetLeftOutCommunities(PostsWidgetSource("norge"), hidden = setOf("norge"), muted = emptySet()))
    }

    @Test
    fun theWidgetLeavesOutWhatHomeFiltersHidesOrHasRead() {
        val preferences = context.getSharedPreferences("widgetaudit01", Context.MODE_PRIVATE)
        preferences.edit {
            ContentFilters(words = setOf("spoiler"), users = setOf("spammer")).toStorageMap()
                .forEach { (key, value) -> putString(key, value) }
            putStringSet(accountPostActionsPreferenceKey("me", ACCOUNT_ACTION_FIELD_HIDDEN), setOf("t3_hidden"))
            putStringSet(accountPostActionsPreferenceKey("me", ACCOUNT_ACTION_FIELD_READ), setOf("t3_read"))
            putBoolean(accountPostActionsPreferenceKey("me", ACCOUNT_ACTION_FIELD_HIDE_READ), true)
        }
        val posts = listOf(
            post("t3_ok"),
            post("t3_word", title = "A big spoiler for tonight"),
            post("t3_user", author = "spammer"),
            post("t3_hidden"),
            post("t3_read"),
        )

        val shown = postsWidgetContent(
            accountStableId = "reddit:me",
            source = PostsWidgetSource.Home,
            posts = posts,
            hidesContent = false,
            showNsfwPosts = false,
            hiddenCommunities = emptySet(),
            readerHides = widgetReaderHides(preferences, "me"),
        )
        assertEquals(listOf("t3_ok"), shownIds(shown))
    }

    @Test
    fun theHomeHeaderOpensHome() {
        val intent = PostsWidgetActions(context).openSource(PostsWidgetSource.Home)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(RedditTarget.Feed(FeedSource.HOME), resolveRedditTarget(intent.dataString))
        assertNull("a bare relative path is still nothing", resolveRedditTarget("/"))
    }

    @Test
    fun theSetupWearsTheReadersTheme() {
        val preferences = context.getSharedPreferences("widgetaudit01-theme", Context.MODE_PRIVATE)
        preferences.edit {
            putString(SubshellSettings.THEME_MODE, ThemeMode.DARK.name)
            putBoolean(SubshellSettings.DYNAMIC_COLOR, false)
            putString(SubshellSettings.THEME_COLOUR, ThemeColour.PURPLE.name)
            putString(SubshellSettings.APP_UI_SCALE, AppUiScale.LARGER.name)
        }
        val theme = storedThemeSettings(preferences)
        assertEquals(ThemeMode.DARK, theme.themeMode)
        assertFalse(theme.dynamicColor)
        assertEquals(ThemeColour.PURPLE, theme.themeColour)
        assertEquals(AppUiScale.LARGER, theme.appUiScale)
    }

    @Test
    fun aRecreationAfterThePickKeepsTheChoice() {
        ensureWorkManagerInitialized(context)
        val widgetId = 43
        shadowOf(AppWidgetManager.getInstance(context)).addBoundWidget(
            widgetId,
            AppWidgetProviderInfo().apply { provider = ComponentName(context, PostsWidgetReceiver::class.java) },
        )
        val intent = Intent(context, PostsWidgetConfigureActivity::class.java)
            .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        // What the activity saved after the pick, before the widget update finished it.
        val saved = Bundle().apply {
            putBoolean("unlocked", true)
            putBoolean("chosen", true)
        }
        val activity = Robolectric.buildActivity(PostsWidgetConfigureActivity::class.java, intent)
            .create(saved)
            .get()
        assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
        // The picker is not shown again; the widget update then finishes the setup (Glance's
        // update does not complete under Robolectric, so the finish itself is not awaited).
        val content = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
        assertEquals(0, content.childCount)
    }
}
