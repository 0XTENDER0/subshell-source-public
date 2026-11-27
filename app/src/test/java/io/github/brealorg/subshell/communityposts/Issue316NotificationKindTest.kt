package io.github.brealorg.subshell.communityposts

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.auth.CommunityComment
import io.github.brealorg.subshell.data.auth.reddit.RedditCommunityIconAboutDataDto
import io.github.brealorg.subshell.data.auth.reddit.RedditCommunityIconAboutDto
import io.github.brealorg.subshell.data.auth.reddit.iconUrl
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.ui.hiddenCommunityNamesPreferenceKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * #316 (owner 2026-11-23): a new-post notification read "r/boostforreddit /
 * Thumbnail not available", and the post's title looked like an error from
 * the app. ISSUE316_A_NOTIFICATION_SAYS_WHAT_IT_IS_V1: the title says what
 * arrived and where. ISSUE316_THE_COMMUNITY_ICON_IS_THE_LARGE_ICON_V1: the
 * community's icon is the large icon, never on NSFW or hidden content.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Issue316NotificationKindTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val account = "reddit:redreader:t2_me"

    @Before
    fun allowNotifications() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        context.getSharedPreferences(COMMUNITY_POST_WATCH_PREFERENCES, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun post(id: String, title: String, nsfw: Boolean = false) = Post(
        id = "t3_$id",
        community = "boostforreddit",
        author = "someone",
        age = "1h",
        title = title,
        score = 1,
        comments = 0,
        kind = PostKind.TEXT,
        nsfw = nsfw,
        permalink = "/r/boostforreddit/comments/$id/slug/",
    )

    private fun comment(id: String, nsfw: Boolean = false) = CommunityComment(
        id = id,
        author = "someone",
        body = "Works for me",
        postTitle = "Thumbnail not available",
        permalink = "/r/boostforreddit/comments/abc/slug/$id/",
        nsfw = nsfw,
    )

    private fun shown(): List<StatusBarNotification> =
        shadowOf(context.getSystemService(NotificationManager::class.java)).activeNotifications
            .filterNot { it.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0 }

    private fun StatusBarNotification.title() = notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private fun StatusBarNotification.text() = notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    private fun icon(): Bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)

    @Test
    fun aPostTitleThatReadsLikeAStatusLineSitsUnderANewPostTitle() {
        CommunityPostNotificationCenter.postNewPosts(
            context,
            account,
            "boostforreddit",
            listOf(post("a", "Thumbnail not available")),
        )
        val single = shown().single()
        assertEquals("New post in r/boostforreddit", single.title())
        assertEquals("Thumbnail not available", single.text())
    }

    @Test
    fun aCommentNamesItsKindInTheTitleAndItsAuthorAndPostInTheText() {
        CommunityPostNotificationCenter.postNewComments(context, account, "boostforreddit", listOf(comment("c1")))
        val single = shown().single()
        assertEquals("New comment in r/boostforreddit", single.title())
        assertEquals("u/someone on “Thumbnail not available”: Works for me", single.text())
    }

    @Test
    @Config(qualifiers = "nb")
    fun theTitleIsTranslated() {
        CommunityPostNotificationCenter.postNewPosts(context, account, "boostforreddit", listOf(post("a", "Hei")))
        assertEquals("Nytt innlegg i r/boostforreddit", shown().single().title())
    }

    @Test
    fun theCommunityIconIsTheLargeIconButNeverOnAnNsfwPost() {
        CommunityPostNotificationCenter.postNewPosts(
            context,
            account,
            "boostforreddit",
            listOf(post("a", "Plain"), post("b", "Secret", nsfw = true)),
            communityIcon = icon(),
        )
        val byText = shown().associateBy { it.text() }
        assertNotNull(byText.getValue("Plain").notification.getLargeIcon())
        assertNull(byText.getValue("NSFW post, title hidden").notification.getLargeIcon())
    }

    @Test
    fun aHiddenCommunityShowsNeitherItsNameNorItsIcon() {
        context.getSharedPreferences(COMMUNITY_POST_WATCH_PREFERENCES, Context.MODE_PRIVATE).edit()
            .putStringSet(hiddenCommunityNamesPreferenceKey(account), setOf("BoostForReddit"))
            .commit()
        assertEquals(false, CommunityPostNotificationCenter.showsContent(context, account, "boostforreddit"))
        CommunityPostNotificationCenter.postNewComments(
            context,
            account,
            "boostforreddit",
            listOf(comment("c1")),
            communityIcon = icon(),
        )
        val single = shown().single()
        assertEquals("subshell", single.title())
        assertNull(single.notification.getLargeIcon())
    }

    @Test
    fun theIconUrlIsTheCommunityIconAndNoneForAnNsfwCommunity() {
        fun about(icon: String? = null, old: String? = null, nsfw: Boolean = false) =
            RedditCommunityIconAboutDto(RedditCommunityIconAboutDataDto(icon, old, nsfw))
        assertEquals(
            "https://styles.redditmedia.com/t5_x/icon.png?width=256&s=abc",
            about("https://styles.redditmedia.com/t5_x/icon.png?width=256&amp;s=abc", "https://b.thumbs.redditmedia.com/old.png").iconUrl(),
        )
        assertEquals("https://b.thumbs.redditmedia.com/old.png", about("", "https://b.thumbs.redditmedia.com/old.png").iconUrl())
        assertNull(about("http://styles.redditmedia.com/icon.png").iconUrl())
        assertNull(about("https://styles.redditmedia.com/icon.png", nsfw = true).iconUrl())
    }

    @Test
    fun theIconIsASquareOfTheLargeIconSizeAndAFailedReadLeavesItOut() = runBlocking {
        val size = context.resources.getDimensionPixelSize(android.R.dimen.notification_large_icon_width)
        val wide = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
        val square = communityNotificationIcon(context, "boostforreddit", loadBitmap = { wide }) { "https://x/icon.png" }
        assertEquals(size, square!!.width)
        assertEquals(size, square.height)

        assertNull(communityNotificationIcon(context, "boostforreddit", loadBitmap = { wide }) { null })
        assertNull(communityNotificationIcon(context, "boostforreddit", loadBitmap = { error("offline") }) { "https://x/icon.png" })
    }
}
