package io.github.brealorg.subshell.ui.components

import io.github.brealorg.subshell.model.feedImageUri
import io.github.brealorg.subshell.model.thumbnailTargetWidthPx
import androidx.compose.ui.res.pluralStringResource
import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.ui.ListThumbnailSide
import io.github.brealorg.subshell.ui.PostLayout
import io.github.brealorg.subshell.ui.SensitiveMediaPreviewMode
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.externalPostUrl
import io.github.brealorg.subshell.ui.noticeFailure
import io.github.brealorg.subshell.ui.shortAge
import io.github.brealorg.subshell.ui.symbols.Symbols

/**
 * ISSUE234_FEED_POST_LAYOUTS_V1 (owner 2026-10-18): Compact, List and Grid. They
 * share PostCard's state, swipe actions, menu and dialogs; only the drawing
 * differs. No vote buttons (owner): voting and saving go through swipe actions,
 * the menu and TalkBack's custom actions. Media is a still picture here; only
 * Large plays video and animates GIFs.
 */
@Composable
internal fun FeedPostLayoutContent(
    post: Post,
    state: SubshellState,
    layout: PostLayout,
    vote: Int,
    saved: Boolean,
    read: Boolean,
    onOpen: () -> Unit,
    onComments: () -> Unit,
    onOpenCommunity: () -> Unit,
    overflowMenu: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions = feedPostAccessibilityActions(post, state, vote, saved, onComments)
    val openModifier = Modifier
        .clickable(onClickLabel = stringResource(R.string.feed_open_post), role = Role.Button, onClick = onOpen)
        .semantics(mergeDescendants = true) { customActions = actions }
    when (layout) {
        PostLayout.COMPACT -> CompactPostCard(post, state, vote, saved, read, onOpenCommunity, overflowMenu, modifier, openModifier)
        PostLayout.LIST -> ListPostRow(post, state, vote, saved, read, overflowMenu, modifier, openModifier)
        PostLayout.GRID -> GridPostTile(post, state, read, overflowMenu, modifier, openModifier)
        PostLayout.LARGE -> Unit
    }
}

@Composable
private fun feedPostAccessibilityActions(
    post: Post,
    state: SubshellState,
    vote: Int,
    saved: Boolean,
    onComments: () -> Unit,
): List<CustomAccessibilityAction> = buildList {
    if (state.postVoteControlEnabled(post)) {
        add(CustomAccessibilityAction(stringResource(if (vote == 1) R.string.feed_action_remove_upvote else R.string.feed_action_upvote)) { state.vote(post, 1); true })
        add(CustomAccessibilityAction(stringResource(if (vote == -1) R.string.feed_action_remove_downvote else R.string.feed_action_downvote)) { state.vote(post, -1); true })
    }
    if (state.postSaveControlEnabled(post)) {
        add(CustomAccessibilityAction(stringResource(if (saved) R.string.feed_action_unsave else R.string.feed_action_save)) { state.toggleSaved(post); true })
    }
    add(CustomAccessibilityAction(stringResource(R.string.feed_action_comments)) { onComments(); true })
    // FEEDCARDAUDIT01_EVERY_LAYOUT_CAN_SHARE_A_POST_V1
    val context = androidx.compose.ui.platform.LocalContext.current
    val notices = io.github.brealorg.subshell.ui.error.LocalViewportErrorHostState.current
    add(CustomAccessibilityAction(stringResource(R.string.feed_share)) {
        io.github.brealorg.subshell.ui.sharePostLink(context, post, notices); true
    })
}

@Composable
private fun CompactPostCard(
    post: Post,
    state: SubshellState,
    vote: Int,
    saved: Boolean,
    read: Boolean,
    onOpenCommunity: () -> Unit,
    overflowMenu: @Composable () -> Unit,
    modifier: Modifier,
    openModifier: Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(openModifier.padding(start = 12.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // FEEDCARDAUDIT01_THE_LABELS_BELONG_TO_THE_POST_V1: only the community
                // is the community button; the unread mark and labels are the post's.
                PostMetaLine(post, state, read, Modifier.weight(1f), onOpenCommunity = onOpenCommunity)
                overflowMenu()
            }
            Text(
                text = post.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 12.dp),
            )
            if (postThumbnailAvailable(post)) {
                PostThumbnail(
                    post = post,
                    state = state,
                    modifier = Modifier
                        .padding(top = 8.dp, end = 12.dp)
                        .fillMaxWidth()
                        .height(CompactMediaHeight)
                        .clip(MaterialTheme.shapes.small),
                )
            }
            PostStatsLine(post, state, vote, saved, Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun ListPostRow(
    post: Post,
    state: SubshellState,
    vote: Int,
    saved: Boolean,
    read: Boolean,
    overflowMenu: @Composable () -> Unit,
    modifier: Modifier,
    openModifier: Modifier,
) {
    val thumbnailLeft = state.listThumbnailSide == ListThumbnailSide.LEFT
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = openModifier
                .heightIn(min = 72.dp)
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val hasThumbnail = postThumbnailAvailable(post, linkTile = true)
            val thumbnail: @Composable () -> Unit = {
                if (hasThumbnail) {
                    PostThumbnail(
                        post = post,
                        state = state,
                        modifier = Modifier
                            .size(ListThumbnailSize)
                            .clip(MaterialTheme.shapes.small),
                    )
                }
            }
            if (thumbnailLeft && hasThumbnail) {
                thumbnail()
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                PostMetaLine(post, state, read)
                Text(
                    text = post.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                PostStatsLine(post, state, vote, saved, Modifier.padding(top = 4.dp))
            }
            if (!thumbnailLeft && hasThumbnail) {
                Spacer(Modifier.width(12.dp))
                thumbnail()
            }
            Box(Modifier.align(Alignment.Top)) { overflowMenu() }
        }
    }
}

@Composable
private fun GridPostTile(
    post: Post,
    state: SubshellState,
    read: Boolean,
    overflowMenu: @Composable () -> Unit,
    modifier: Modifier,
    openModifier: Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(openModifier) {
            // Every tile has the same picture shape and a two-line title, so a
            // row's tiles line up (owner chose even rows).
            Box {
            if (postThumbnailAvailable(post)) {
                PostThumbnail(post = post, state = state, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
            } else {
                val accent = state.communityFor(post.community)?.let { Color(it.accent) } ?: accentFor(post.community)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .background(accent.copy(alpha = 0.16f))
                        .padding(12.dp),
                ) {
                    // FEEDCARDAUDIT01_A_GRID_TILE_HIDES_A_SPOILER_TEXT_V1: a spoiler or NSFW
                    // text post shows no body; its labels (below) say why.
                    val marked = postWithThumbnailSensitivity(post)
                    if (!(marked.spoiler || marked.nsfw)) {
                        Text(
                            text = post.body.ifBlank { post.title },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            // FEEDCARDAUDIT01_A_GRID_TILE_SHOWS_THE_POST_LABELS_V1: on the square, so every
            // tile keeps the same height (owner chose even rows).
            PostLabelsRow(post, Modifier.align(Alignment.TopStart).padding(6.dp))
            }
            Text(
                text = post.title,
                style = MaterialTheme.typography.labelLarge,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 10.dp, top = 8.dp, end = 10.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val score = state.effectivePostScore(post)
                    val pointsDescription = pluralStringResource(R.plurals.points_count, score, score)
                    Text(
                        text = state.subredditLabel(post.community),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        text = " · ${compactNumber(score)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.semantics { contentDescription = pointsDescription },
                    )
                    // FEEDCARDAUDIT01_THE_GRID_UNREAD_MARK_IS_THE_DOT_V1: was an English " · new".
                    if (shouldShowUnreadMarker(state.showUnreadMarker, read)) {
                        Spacer(Modifier.width(6.dp))
                        UnreadDot()
                    }
                }
                overflowMenu()
            }
        }
    }
}

/** Community, age, unread dot and the labels a reader must see before opening. */
@Composable
private fun PostMetaLine(
    post: Post,
    state: SubshellState,
    read: Boolean,
    modifier: Modifier = Modifier,
    onOpenCommunity: (() -> Unit)? = null,
) {
    val identity = state.communityFor(post.community)
    val accent = identity?.let { Color(it.accent) } ?: accentFor(post.community)
    Row(
        modifier = modifier.heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .heightIn(min = 32.dp)
                .then(
                    if (onOpenCommunity == null) {
                        Modifier
                    } else {
                        Modifier
                            .clip(MaterialTheme.shapes.small)
                            .clickable(
                                onClickLabel = stringResource(R.string.feed_open_community),
                                role = Role.Button,
                                onClick = onOpenCommunity,
                            )
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RemoteIdentityImage(
                uri = identity?.iconImageUri,
                contentDescription = null,
                modifier = Modifier.size(20.dp).clip(CircleShape),
            ) {
                // The name is read beside it; the letter avatar is decorative too.
                CommunityAvatar(
                    name = post.community,
                    accent = accent,
                    modifier = Modifier.fillMaxSize().clearAndSetSemantics {},
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.feed_text, state.subredditLabel(post.community), shortAge(post.age)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (shouldShowUnreadMarker(state.showUnreadMarker, read)) {
            Spacer(Modifier.width(6.dp))
            UnreadDot()
        }
        postLabels(post, showRemoved = postShowsRemoved(post, LocalModeratorQuickActions.current)).forEach { label ->
            Spacer(Modifier.width(6.dp))
            PostLabelText(label)
        }
    }
}

@Composable
private fun UnreadDot() {
    val unreadDescription = stringResource(R.string.feed_unread_post)
    Box(
        Modifier
            .size(6.dp)
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            .semantics { contentDescription = unreadDescription },
    )
}

@Composable
private fun PostLabelText(label: PostLabel) {
    Text(
        text = stringResource(label.labelRes),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = if (label.warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
        maxLines = 1,
    )
}

@Composable
private fun PostLabelsRow(post: Post, modifier: Modifier = Modifier) {
    val labels = postLabels(post, showRemoved = postShowsRemoved(post, LocalModeratorQuickActions.current))
    if (labels.isEmpty()) return
    androidx.compose.foundation.layout.FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEach { label ->
            Surface(shape = MaterialTheme.shapes.extraSmall, color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)) {
                Box(Modifier.padding(horizontal = 4.dp, vertical = 1.dp)) { PostLabelText(label) }
            }
        }
    }
}

/**
 * FEEDCARDAUDIT01_POST_LABELS_ARE_IN_THE_APPS_LANGUAGE_V1 (code review 2026-11-29): the labels
 * were English literals and their colour was picked by comparing the shown text.
 */
internal enum class PostLabel(@androidx.annotation.StringRes val labelRes: Int, val warning: Boolean) {
    REMOVED(R.string.feed_label_removed, warning = true),
    PINNED(R.string.feed_label_pinned, warning = false),
    MOD(R.string.feed_label_mod, warning = false),
    SPOILER(R.string.feed_spoiler, warning = false),
    NSFW(R.string.feed_nsfw, warning = true),
}

internal fun postLabels(post: Post, showRemoved: Boolean = false): List<PostLabel> = buildList {
    // ISSUE295_REMOVED_POST_IS_MARKED_V1
    if (showRemoved) add(PostLabel.REMOVED)
    if (post.pinned) add(PostLabel.PINNED)
    if (post.moderatorPost) add(PostLabel.MOD)
    if (post.spoiler) add(PostLabel.SPOILER)
    if (post.nsfw) add(PostLabel.NSFW)
}

@Composable
private fun PostStatsLine(post: Post, state: SubshellState, vote: Int, saved: Boolean, modifier: Modifier = Modifier) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(
            imageVector = if (vote == -1) Symbols.ArrowDownward else Symbols.ArrowUpward,
            contentDescription = when (vote) {
                1 -> stringResource(R.string.all_upvoted)
                -1 -> stringResource(R.string.all_downvoted)
                else -> null
            },
            modifier = Modifier.size(16.dp),
            tint = when (vote) {
                1 -> MaterialTheme.colorScheme.primary
                -1 -> MaterialTheme.colorScheme.tertiary
                else -> quiet
            },
        )
        val pointsDescription = pluralStringResource(
            R.plurals.points_count,
            state.effectivePostScore(post),
            state.effectivePostScore(post),
        )
        Text(
            text = compactNumber(state.effectivePostScore(post)),
            style = MaterialTheme.typography.labelMedium,
            color = quiet,
            modifier = Modifier.semantics { contentDescription = pointsDescription },
        )
        Spacer(Modifier.width(8.dp))
        Icon(Symbols.Comment, contentDescription = null, modifier = Modifier.size(16.dp), tint = quiet)
        val commentsDescription = pluralStringResource(R.plurals.comments_count, post.comments, post.comments)
        Text(
            text = compactNumber(post.comments),
            style = MaterialTheme.typography.labelMedium,
            color = quiet,
            modifier = Modifier.semantics { contentDescription = commentsDescription },
        )
        if (saved) {
            Spacer(Modifier.width(8.dp))
            Icon(Symbols.BookmarkFilled, contentDescription = stringResource(R.string.feed_saved), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        }
        if (post.kind == PostKind.LINK) {
            post.domain?.takeIf(String::isNotBlank)?.let { domain ->
                Spacer(Modifier.width(8.dp))
                Text(domain, style = MaterialTheme.typography.labelMedium, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Whether a post has a picture to show. A link without a preview has none; List
 * still gives it a small link tile ([linkTile]), Compact and Grid show text.
 */
internal fun postThumbnailAvailable(post: Post, linkTile: Boolean = false): Boolean = when {
    postThumbnailUri(post) != null || (post.mediaAsset ?: post.gallery.firstOrNull()?.asset) != null -> true
    post.kind in MediaViewerKinds -> true
    post.kind == PostKind.LINK -> linkTile
    else -> false
}

internal fun postThumbnailUri(post: Post): String? =
    post.remoteImageUri?.takeIf(String::isNotBlank)
        ?: post.gallery.firstOrNull()?.remoteImageUri?.takeIf(String::isNotBlank)

/**
 * ISSUE312_FEED_IMAGES_USE_REDDITS_SCALED_COPIES_V1: the same copy a Large card
 * shows (and "Save for offline" stores), not the original.
 */
internal fun postThumbnailFeedUri(post: Post, targetWidthPx: Int): String? =
    post.feedImageUri(targetWidthPx)?.takeIf(String::isNotBlank)
        ?: post.gallery.firstOrNull()?.feedImageUri(targetWidthPx)?.takeIf(String::isNotBlank)

/**
 * A still picture of a post. Sensitive media follows the reader's setting
 * exactly as Large does: hidden shows nothing, load-on-tap loads nothing until
 * tapped, blurred stays blurred until revealed.
 */
@Composable
internal fun PostThumbnail(post: Post, state: SubshellState, modifier: Modifier = Modifier) {
    val sensitive = postThumbnailSensitive(post)
    // FEEDCARDAUDIT01_A_CROSSPOSTS_SOURCE_FLAGS_COVER_ITS_THUMBNAIL_V1: the uncover and reveal
    // rules read the merged marks too, as Large's embedded crosspost does (ISSUE83).
    val marked = postWithThumbnailSensitivity(post)
    // NSFWMEDIA01_SHOW_NSFW_MEDIA_SETTING_V1
    val revealed = !sensitive || post.id in state.revealedMediaIds || state.nsfwMediaShownUncovered(marked)
    val mode = state.sensitiveMediaPreviewMode
    val hidden = sensitive && !revealed && mode == SensitiveMediaPreviewMode.HIDE_PREVIEW
    val coverOnly = sensitive && !revealed && mode == SensitiveMediaPreviewMode.LOAD_ON_TAP
    // LINKLABEL01_TALKBACK_READS_THE_DOMAIN_NOT_THE_ADDRESS_V1
    val label = postMediaDescription(post).asString()
    val uriHandler = LocalUriHandler.current
    val cleanLinks = LocalCleanLinks.current
    val notices = io.github.brealorg.subshell.ui.error.LocalViewportErrorHostState.current
    // FEEDCARDAUDIT01_AN_UNOPENABLE_LINK_SAYS_SO_V1: as Large's openExternalLink (ISSUE222).
    val openLink: (() -> Unit)? = if (post.kind == PostKind.LINK) {
        externalPostUrl(post, cleanLinks)?.let { url ->
            fun() {
                runCatching { uriHandler.openUri(url) }.onFailure {
                    notices?.noticeFailure(
                        io.github.brealorg.subshell.ui.UiText.Resource(R.string.nt_couldn_t_open_the_link_2),
                        io.github.brealorg.subshell.ui.UiText.Resource(R.string.nt_no_app_on_this_device_can_open_2),
                    )
                }
            }
        }
    } else {
        null
    }
    // A tap on a still opens what Large's media opens; a post kind without
    // its own media viewer leaves the tap to the row (it opens the post).
    val onClick: (() -> Unit)? = when {
        // FEEDCARDAUDIT01_A_HIDDEN_LINK_OPENS_THE_LINK_V1: a link has no media to view.
        hidden && post.kind == PostKind.LINK -> openLink
        hidden -> ({ state.openMedia(post) })
        sensitive && !revealed -> ({ state.revealMedia(marked) })
        post.kind == PostKind.LINK -> openLink
        post.kind in MediaViewerKinds -> ({ state.openMedia(post) })
        else -> null
    }
    // FEEDCARDAUDIT01_A_THUMBNAIL_DRAWS_IN_ITS_FIRST_FRAME_V1 (code review 2026-11-29): the
    // tile's size waited for its first layout, so a picture already in memory flashed empty
    // each time a row came back into view; the size is the tile's constraints now.
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = modifier
            .testTag(POST_THUMBNAIL_TEST_TAG)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .then(
                if (onClick == null) {
                    Modifier
                } else {
                    Modifier.clickable(
                        onClickLabel = when {
                            hidden && post.kind == PostKind.LINK -> stringResource(R.string.feed_open_link)
                            hidden -> stringResource(R.string.all_open_hidden_media)
                            sensitive && !revealed -> stringResource(R.string.all_show_sensitive_media)
                            post.kind == PostKind.LINK -> stringResource(R.string.feed_open_link)
                            else -> stringResource(R.string.all_open_media)
                        },
                        role = Role.Button,
                        onClick = onClick,
                    )
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val tile = IntSize(
            if (constraints.hasBoundedWidth) constraints.maxWidth else 0,
            if (constraints.hasBoundedHeight) constraints.maxHeight else 0,
        )
        when {
            hidden -> Icon(Symbols.VisibilityOff, contentDescription = stringResource(R.string.feed_sensitive_media_hidden), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            coverOnly -> Icon(Symbols.Visibility, contentDescription = stringResource(R.string.feed_sensitive_media_tap_to_load), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> {
                val blurModifier = if (revealed) Modifier else Modifier.blur(16.dp)
                // ISSUE315_A_PICTURE_IS_DECODED_TO_THE_SIZE_SHOWN_V1: the copy and
                // the decode follow the tile; the feed copy is what may be stored.
                val feedTargetWidthPx = rememberFeedImageTargetWidthPx()
                val feedUri = postThumbnailFeedUri(post, feedTargetWidthPx)
                val uri = if (tile.width == 0 || tile.height == 0) {
                    feedUri
                } else {
                    postThumbnailFeedUri(post, minOf(feedTargetWidthPx, thumbnailTargetWidthPx(tile.width, tile.height)))
                }
                val asset = post.mediaAsset ?: post.gallery.firstOrNull()?.asset
                when {
                    uri != null -> RemoteImage(
                        uri = uri,
                        thumbnail = RemoteThumbnail(tile.width, tile.height, feedUri),
                        fallbackUri = postThumbnailUri(post),
                        label = label,
                        modifier = Modifier.fillMaxSize().then(blurModifier),
                        contentScale = ContentScale.Crop,
                        aspectRatio = null,
                        showFailureDetails = false,
                    )
                    asset != null -> LocalAssetStill(asset, label, Modifier.fillMaxSize().then(blurModifier))
                    else -> Unit
                }
                // FEEDCARDAUDIT01_A_BLURRED_THUMBNAIL_IS_COVERED_BELOW_ANDROID_12_V1: blur does
                // nothing below Android 12; the cover Large uses (ISSUE84) hides it there.
                if (!revealed && postThumbnailCoverAlpha() >= 1f) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .testTag(POST_THUMBNAIL_COVER_TEST_TAG)
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHighest,
                            ),
                    )
                }
                if (uri == null && asset == null && post.kind == PostKind.LINK) {
                    Icon(Symbols.Link, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    thumbnailBadge(post)?.let { icon -> ThumbnailBadge(icon, Modifier.align(Alignment.Center)) }
                }
            }
        }
    }
}

/**
 * The cover over a "blurred" thumbnail where blur does nothing (below Android 12, 1f); from
 * Android 12 the blur itself hides the picture, as before. Overridable in tests.
 */
internal var postThumbnailCoverAlpha: () -> Float = { preloadedSensitiveCoverAlpha() }

/**
 * Whether a thumbnail is sensitive, as Large decides it: picture kinds, and a link only with a
 * preview (FEEDCARDAUDIT01_A_HIDDEN_LINK_OPENS_THE_LINK_V1).
 * FEEDCARDAUDIT01_A_CROSSPOSTS_SOURCE_FLAGS_COVER_ITS_THUMBNAIL_V1: a crosspost shows its
 * source's picture, so the source's NSFW or spoiler mark counts too (as ISSUE83 in Large).
 */
internal fun postThumbnailSensitive(post: Post): Boolean {
    val hasSensitivePreview = when (post.kind) {
        // A CROSSPOST thumbnail is the source's picture.
        PostKind.IMAGE, PostKind.VIDEO, PostKind.GIF, PostKind.GALLERY, PostKind.CROSSPOST -> true
        PostKind.LINK -> postThumbnailUri(post) != null
        else -> false
    }
    val marked = postWithThumbnailSensitivity(post)
    return hasSensitivePreview && (marked.spoiler || marked.nsfw)
}

/** The post with its crosspost source's NSFW and spoiler marks added. */
internal fun postWithThumbnailSensitivity(post: Post): Post {
    val source = post.crosspost ?: return post
    if ((source.nsfw || post.nsfw) == post.nsfw && (source.spoiler || post.spoiler) == post.spoiler) return post
    return post.copy(nsfw = post.nsfw || source.nsfw, spoiler = post.spoiler || source.spoiler)
}

private fun thumbnailBadge(post: Post): ImageVector? = when (post.kind) {
    PostKind.VIDEO, PostKind.GIF -> Symbols.PlayArrowFilled
    PostKind.GALLERY -> Symbols.PhotoLibrary
    PostKind.LINK -> Symbols.Link
    else -> null
}

@Composable
private fun ThumbnailBadge(icon: ImageVector, modifier: Modifier) {
    Surface(modifier = modifier, shape = CircleShape, color = Color.Black.copy(alpha = 0.5f), contentColor = Color.White) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(4.dp).size(18.dp))
    }
}

/** First frame of a bundled picture or GIF (sample posts), decoded once. */
@Composable
private fun LocalAssetStill(asset: io.github.brealorg.subshell.model.MediaAsset, label: String, modifier: Modifier) {
    val resource = presentationMediaResource(asset) ?: return
    val resources = LocalResources.current
    val bitmap = remember(resources, resource) { BitmapFactory.decodeResource(resources, resource)?.asImageBitmap() } ?: return
    Image(bitmap = bitmap, contentDescription = label, contentScale = ContentScale.Crop, modifier = modifier)
}

internal const val POST_THUMBNAIL_TEST_TAG = "post-thumbnail"
internal const val POST_THUMBNAIL_COVER_TEST_TAG = "post-thumbnail-cover"
private val MediaViewerKinds = setOf(PostKind.IMAGE, PostKind.VIDEO, PostKind.GIF, PostKind.GALLERY)
internal val PostLayoutMenuWidth = 200.dp

/**
 * SEARCHBAR_HEADER_V1 (fork): the post layout choices as a menu anchored to any row (the side
 * menu's "Post layout"), the same choices the header button offers.
 */
@Composable
internal fun PostLayoutDropdown(state: SubshellState, expanded: Boolean, onDismiss: () -> Unit) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.width(PostLayoutMenuWidth),
    ) {
        PostLayout.entries.forEach { layout ->
            DropdownMenuItem(
                text = { Text(stringResource(layout.labelRes)) },
                modifier = Modifier.semantics { selected = layout == state.postLayout },
                leadingIcon = { Icon(postLayoutIcon(layout), contentDescription = null) },
                trailingIcon = if (layout == state.postLayout) {
                    { Icon(Symbols.Check, contentDescription = null) }
                } else {
                    null
                },
                onClick = {
                    state.updatePostLayout(layout)
                    if (layout != PostLayout.LIST) onDismiss()
                },
            )
        }
        if (state.postLayout == PostLayout.LIST) {
            HorizontalDivider()
            ListThumbnailSide.entries.forEach { side ->
                DropdownMenuItem(
                    text = { Text("Thumbnail ${stringResource(side.labelRes).lowercase()}") },
                    modifier = Modifier.semantics { selected = side == state.listThumbnailSide },
                    trailingIcon = if (side == state.listThumbnailSide) {
                        { Icon(Symbols.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        state.updateListThumbnailSide(side)
                        onDismiss()
                    },
                )
            }
        }
    }
}
private val CompactMediaHeight = 160.dp
private val ListThumbnailSize = 72.dp

/**
 * ISSUE234_LAYOUT_CHOICE_BESIDE_THE_FEED_V1 (owner 2026-10-18): the layout is
 * chosen where the feed is read, beside its sort (Drive and Files put their
 * list/grid choice in the toolbar). The icon shows the current layout. It is the
 * same setting as Settings → Feeds → Post layout.
 */
@Composable
internal fun PostLayoutMenuButton(state: SubshellState, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { expanded = true }) {
            Icon(postLayoutIcon(state.postLayout), contentDescription = stringResource(R.string.feed_post_layout, stringResource(state.postLayout.labelRes)))
        }
        // One width for every choice: the menu was as wide as its longest row,
        // so "Compact ✓" and List's thumbnail rows moved it sideways (owner, phone).
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.width(PostLayoutMenuWidth),
        ) {
            PostLayout.entries.forEach { layout ->
                DropdownMenuItem(
                    text = { Text(stringResource(layout.labelRes)) },
                    modifier = Modifier.semantics { selected = layout == state.postLayout },
                    leadingIcon = { Icon(postLayoutIcon(layout), contentDescription = null) },
                    trailingIcon = if (layout == state.postLayout) {
                        { Icon(Symbols.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        state.updatePostLayout(layout)
                        if (layout != PostLayout.LIST) expanded = false
                    },
                )
            }
            if (state.postLayout == PostLayout.LIST) {
                HorizontalDivider()
                ListThumbnailSide.entries.forEach { side ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (side == ListThumbnailSide.LEFT) R.string.feed_thumbnail_left else R.string.feed_thumbnail_right,
                                ),
                            )
                        },
                        modifier = Modifier.semantics { selected = side == state.listThumbnailSide },
                        trailingIcon = if (side == state.listThumbnailSide) {
                            { Icon(Symbols.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        onClick = {
                            state.updateListThumbnailSide(side)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

internal fun postLayoutIcon(layout: PostLayout): ImageVector = when (layout) {
    PostLayout.LARGE -> Symbols.ViewAgenda
    PostLayout.COMPACT -> Symbols.ViewDay
    PostLayout.LIST -> Symbols.ViewList
    PostLayout.GRID -> Symbols.GridView
}
