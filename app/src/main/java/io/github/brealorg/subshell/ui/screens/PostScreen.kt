package io.github.brealorg.subshell.ui.screens

import io.github.brealorg.subshell.ui.UiText
import androidx.compose.ui.res.pluralStringResource
import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import io.github.brealorg.subshell.data.error.FailureDetails
import io.github.brealorg.subshell.data.error.LocalFailureKind
import io.github.brealorg.subshell.ui.ScreenMargin
import io.github.brealorg.subshell.ui.CommentLayoutStyle
import io.github.brealorg.subshell.ui.PostCardStyle
import io.github.brealorg.subshell.ui.feedRowItem
import io.github.brealorg.subshell.ui.components.RouteTopBar
import io.github.brealorg.subshell.ui.components.rememberRouteTopBarScrollBehavior
import io.github.brealorg.subshell.ui.error.LocalViewportErrorHostState
import io.github.brealorg.subshell.ui.noticeCopied
import io.github.brealorg.subshell.ui.shortAge
import io.github.brealorg.subshell.ui.symbols.Symbols
import io.github.brealorg.subshell.ui.theme.isDarkScheme
import io.github.brealorg.subshell.ui.theme.withMinContrast
import io.github.brealorg.subshell.ui.uiDebugLog
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import io.github.brealorg.subshell.data.diagnostics.READ_EVENT_THREAD_FIND
import io.github.brealorg.subshell.data.diagnostics.RedditReadDiagnostics
import androidx.compose.runtime.produceState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.LazyListState
import io.github.brealorg.subshell.ui.CommentComposerDraft
import io.github.brealorg.subshell.ui.commentDraftBelongsToAnotherAccount
import io.github.brealorg.subshell.ui.components.AuthorFlairMinVisibleWidth
import io.github.brealorg.subshell.ui.components.hiddenWhenNarrowerThan
import io.github.brealorg.subshell.ui.components.AuthorFlairBadge
import io.github.brealorg.subshell.ui.components.UserTagChip
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
// Comment viewport uses the shared refreshable lazy list below.
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import io.github.brealorg.subshell.data.account.ModeratorReportTarget
import io.github.brealorg.subshell.data.account.moderatorReportTargetOrNull
import io.github.brealorg.subshell.data.account.normalizeCommentEditFullname
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.data.PostRepository
import io.github.brealorg.subshell.data.account.RedditCommentUiFailureKind
import io.github.brealorg.subshell.data.account.RedditPeopleSearchUiState
import io.github.brealorg.subshell.data.account.RedditCommentsUiState
import io.github.brealorg.subshell.data.account.CommentWriteRequest
import io.github.brealorg.subshell.data.account.CommentWriteUiState
import io.github.brealorg.subshell.data.account.CommentEditRequest
import io.github.brealorg.subshell.data.account.CommentEditUiState
import io.github.brealorg.subshell.data.account.CommentDeleteFailureKind
import io.github.brealorg.subshell.data.account.CommentDeletePhase
import io.github.brealorg.subshell.data.account.CommentDeleteRequest
import io.github.brealorg.subshell.data.account.CommentDeleteUiState
import io.github.brealorg.subshell.data.account.PostEditRequest
import io.github.brealorg.subshell.data.account.PostDeleteFailureKind
import io.github.brealorg.subshell.data.account.PostDeletePhase
import io.github.brealorg.subshell.data.account.PostDeleteRequest
import io.github.brealorg.subshell.data.account.PostDeleteUiState
import io.github.brealorg.subshell.data.account.PostManageMutationRequest
import io.github.brealorg.subshell.data.account.PostManageTarget
import io.github.brealorg.subshell.data.account.PostManageUiState
import io.github.brealorg.subshell.data.account.normalizePostEditFullname
import io.github.brealorg.subshell.data.account.PostEditUiState
import io.github.brealorg.subshell.data.account.OwnContentType
import io.github.brealorg.subshell.data.account.ownContentActions
import io.github.brealorg.subshell.data.RedditCommentSort
import io.github.brealorg.subshell.data.itemsOrEmpty
import io.github.brealorg.subshell.ui.canonicalRedditCommentUrl
import io.github.brealorg.subshell.ui.components.COPY_MENU_ENTRY_LABEL
import io.github.brealorg.subshell.ui.components.CopySheet
import io.github.brealorg.subshell.ui.components.commentCopySheetContent
import io.github.brealorg.subshell.model.CodeSample
import io.github.brealorg.subshell.model.Comment
import io.github.brealorg.subshell.model.isMoreRepliesNode
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.ui.CommentActionPlacement
import io.github.brealorg.subshell.ui.CommentHierarchyStyle
import io.github.brealorg.subshell.ui.CommentThreadColours
import io.github.brealorg.subshell.ui.CommentTimeFormat
import io.github.brealorg.subshell.ui.LocalCodeFontFamily
import io.github.brealorg.subshell.ui.ProfileActivityEvidence
import io.github.brealorg.subshell.ui.CommentMediaPolicy
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.FeedPostEntryTarget
import io.github.brealorg.subshell.ui.VoteColorPalette
import io.github.brealorg.subshell.ui.VoteControlMode
import io.github.brealorg.subshell.ui.commentAncestorIdsForTargets
import io.github.brealorg.subshell.ui.commentSiblingBranchesToCollapse
import io.github.brealorg.subshell.ui.knownCommentIds
import io.github.brealorg.subshell.ui.knownMoreCommentIds
import io.github.brealorg.subshell.ui.newCommentIds
import io.github.brealorg.subshell.ui.newDescendantCount
import io.github.brealorg.subshell.ui.resolveCommentSort
import io.github.brealorg.subshell.ui.shareCommentLink
import io.github.brealorg.subshell.ui.components.ErrorNotice
import io.github.brealorg.subshell.ui.components.CommentAuthorAvatar
import io.github.brealorg.subshell.ui.components.MarkdownText
import io.github.brealorg.subshell.ui.components.LocalUriMedia
import io.github.brealorg.subshell.ui.components.PostCard
import io.github.brealorg.subshell.ui.components.RedditContentReportDialog
import io.github.brealorg.subshell.ui.components.RefreshableLazyColumn
import io.github.brealorg.subshell.ui.components.VoteControl
import io.github.brealorg.subshell.ui.components.compactNumber
import io.github.brealorg.subshell.ui.components.InlineCommentMedia
import io.github.brealorg.subshell.ui.error.ErrorAction
import io.github.brealorg.subshell.ui.error.ErrorActionKind
import io.github.brealorg.subshell.ui.error.ErrorPresentation
import io.github.brealorg.subshell.ui.error.ErrorPresentationKind
import io.github.brealorg.subshell.ui.error.ReportViewportError
import io.github.brealorg.subshell.ui.error.redditCommentsErrorPresentation
import io.github.brealorg.subshell.ui.error.commentDeleteErrorPresentation
import io.github.brealorg.subshell.ui.error.postDeleteErrorPresentation
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import io.github.brealorg.subshell.ui.components.CommentContent
import io.github.brealorg.subshell.ui.components.SwipeActionSurface
import io.github.brealorg.subshell.ui.components.commentSwipeActionEnabled
import io.github.brealorg.subshell.ui.components.commentSwipeActionVisual
import io.github.brealorg.subshell.ui.components.dispatchCommentSwipeAction
import android.util.Log
import androidx.activity.compose.BackHandler
import io.github.brealorg.subshell.ui.components.MarkdownHighlight
import io.github.brealorg.subshell.ui.floatingActionAtStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import io.github.brealorg.subshell.data.account.RedditReportTargetKind
import io.github.brealorg.subshell.ui.components.InlineProgressIndicator

internal fun commentsEntryTargetReady(
    authenticated: Boolean,
    liveStateMatches: Boolean,
    loading: Boolean,
    loadedCommentCount: Int,
): Boolean =
    !authenticated ||
        loadedCommentCount > 0 ||
        (liveStateMatches && !loading)

internal fun commentsForPostSession(
    post: Post,
    accountStableId: String,
    authenticated: Boolean,
    redditCommentsState: RedditCommentsUiState,
    repositoryComments: () -> List<Comment>,
    sort: RedditCommentSort = RedditCommentSort.BEST,
): List<Comment> = if (authenticated) {
    redditCommentsState
        .takeIf { state -> state.matches(accountStableId, post.id, sort) }
        ?.comments
        .orEmpty()
} else {
    repositoryComments()
}


internal object FocusedCommentScrollOwnershipRegistry {
    private const val MAX_ENTRIES = 128
    private val userOwnedTransactions = LinkedHashSet<String>()

    @Synchronized
    fun isUserOwned(transaction: String?): Boolean =
        transaction != null && transaction in userOwnedTransactions

    @Synchronized
    fun markUserOwned(transaction: String?) {
        if (transaction == null) return
        userOwnedTransactions.remove(transaction)
        userOwnedTransactions.add(transaction)
        while (userOwnedTransactions.size > MAX_ENTRIES) {
            userOwnedTransactions.remove(userOwnedTransactions.first())
        }
    }

    @Synchronized
    internal fun clearForTest() {
        userOwnedTransactions.clear()
    }
}

private const val PUBLISHED_COMMENT_WAIT_MS = 10_000L

internal fun commentTimeLabel(
    relativeAge: String,
    createdEpochSeconds: Long?,
    format: CommentTimeFormat,
    zoneId: ZoneId = ZoneId.systemDefault(),
    nowEpochSeconds: Long = Instant.now().epochSecond,
    // LOCALE01_DATES_FOLLOW_THE_DEVICE_LANGUAGE_V1 (owner 2026-10-16): the app is
    // English, but month names and AM/PM follow the device language, as the
    // conversation, profile and backup dates already do.
    locale: Locale = Locale.getDefault(),
): String {
    if (format == CommentTimeFormat.RELATIVE || createdEpochSeconds == null) {
        return relativeAge
    }
    return runCatching {
        val localTime = Instant.ofEpochSecond(createdEpochSeconds).atZone(zoneId)
        val localNow = Instant.ofEpochSecond(nowEpochSeconds).atZone(zoneId)
        if (localTime.toLocalDate() != localNow.toLocalDate()) {
            val datePattern = if (localTime.year == localNow.year) "d MMM" else "d MMM yyyy"
            return@runCatching DateTimeFormatter
                .ofPattern(datePattern, locale)
                .format(localTime)
        }
        when (format) {
            CommentTimeFormat.RELATIVE -> relativeAge
            CommentTimeFormat.LOCAL_24_HOUR ->
                DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).format(localTime)
            CommentTimeFormat.LOCAL_12_HOUR ->
                DateTimeFormatter.ofPattern("h:mm a", locale).format(localTime)
        }
    }.getOrDefault(relativeAge)
}

private fun List<Comment>.findCommentById(commentId: String): Comment? {
    for (comment in this) {
        if (comment.id == commentId) return comment
        comment.children.findCommentById(commentId)?.let { return it }
    }
    return null
}

// LOWUI4_ONLY_SUBSHELL_MEDIA_BLOCKS_AN_EDIT_V1 (OCB-237): the legacy
// Comment.inlineMedia field (old cache rows only) no longer blocks; Reddit's
// media is edited as rich text (ISSUE8B/8C).
internal fun commentContainsUnsupportedEditableInlineMedia(
    body: String,
    hasLocalMedia: Boolean,
): Boolean = hasLocalMedia
// ISSUE8B_RICHTEXT_MEDIA_EDIT_V1: Reddit's image, Giphy and emote placeholders
// no longer block an edit. Reddit refuses them in a plain-text edit
// (INVALID_COMMENT_SUBMISSION), so such an edit is sent as rich text
// (RedditRichTextMediaEdit.kt). Media Subshell attached itself still blocks.

internal fun targetPendingMoreCommentNode(
    comments: List<Comment>,
    focusedCommentId: String,
    loadingMoreNodeId: String?,
    blockedMoreNodeIds: Set<String>,
): Comment? {
    val targetBareId = focusedCommentId
        .trim()
        .removePrefix("t1_")
        .takeIf(String::isNotEmpty)
        ?: return null

    comments.forEach { comment ->
        if (
            comment.isMoreRepliesNode &&
            comment.id != loadingMoreNodeId &&
            comment.id !in blockedMoreNodeIds &&
            comment.moreChildIds.any { childId ->
                childId.equals(targetBareId, ignoreCase = true)
            }
        ) {
            return comment
        }
        targetPendingMoreCommentNode(
            comments = comment.children,
            focusedCommentId = focusedCommentId,
            loadingMoreNodeId = loadingMoreNodeId,
            blockedMoreNodeIds = blockedMoreNodeIds,
        )?.let { return it }
    }
    return null
}



@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PostScreen(
    post: Post,
    state: SubshellState,
    onBack: () -> Unit,
    routeFocusedCommentId: String? = null,
    modifier: Modifier = Modifier,
    // COMPOSERAUDIT01_SIGNED_OUT_REPLIES_ASK_TO_SIGN_IN_V1: starts the Reddit sign-in.
    onConnectAccount: () -> Unit = {},
    redditCommentsState: RedditCommentsUiState = RedditCommentsUiState(),
    // ISSUE229_MENTION_AUTOCOMPLETE_V1: the reader's u/ suggestions from Reddit.
    mentionSearchState: RedditPeopleSearchUiState = RedditPeopleSearchUiState(),
    onSearchMentions: (String) -> Unit = {},
    onRetryRedditComments: (String, String, RedditCommentSort) -> Unit =
        { _, _, _ -> },
    onLoadCachedRedditComments: (String, String, RedditCommentSort) -> Unit =
        { _, _, _ -> },
    onRefreshRedditCommentsPreservingFocusedTarget: (
        String,
        String,
        RedditCommentSort,
        String,
    ) -> Unit = { _, _, _, _ -> },
    onLoadFocusedRedditComment: (
        String,
        String,
        RedditCommentSort,
        String,
    ) -> Unit = { _, _, _, _ -> },
    // OCB581_REFUSED_LOAD_IS_NOT_AWAITED_V1: true when the load started.
    onLoadMoreRedditComments: (
        String,
        String,
        RedditCommentSort,
        String,
    ) -> Boolean = { _, _, _, _ -> false },
    // AUDIT298C_SMALL_NODES_LOAD_TOGETHER_V1: null = one node per round.
    onLoadMoreRedditCommentsTogether: (
        (
            String,
            String,
            RedditCommentSort,
            List<String>,
        ) -> Boolean
    )? = null,
    // ISSUE298_MORE_LOADS_FROM_THE_END_THE_READER_COMES_FROM_V1: null = only from the start.
    onLoadMoreRedditCommentsFromEnd: (
        (
            String,
            String,
            RedditCommentSort,
            String,
        ) -> Boolean
    )? = null,
    onFocusedCommentLandingVerified: (String) -> Unit = {},
    commentWriteState: CommentWriteUiState = CommentWriteUiState(),
    onSubmitComment: (CommentWriteRequest) -> Unit = {},
    // COMPOSER10_COMMENT_MEDIA_RULES_V1
    commentMediaPolicies: Map<String, CommentMediaPolicy> = emptyMap(),
    onLoadCommentMediaPolicy: (String, String) -> Unit = { _, _ -> },
    onAuthorizeCommentWrite: () -> Unit = {},
    onCancelCommentWriteAuthorization: () -> Unit = {},
    onResetCommentWriteState: () -> Unit = {},
    commentEditState: CommentEditUiState = CommentEditUiState(),
    onEditComment: (CommentEditRequest) -> Unit = {},
    onAuthorizeCommentEdit: () -> Unit = {},
    onCancelCommentEditAuthorization: () -> Unit = {},
    onResetCommentEditState: () -> Unit = {},
    onCheckCommentEdit: () -> Unit = {},
    commentDeleteState: CommentDeleteUiState = CommentDeleteUiState(),
    onDeleteComment: (CommentDeleteRequest) -> Unit = {},
    onAuthorizeCommentDelete: () -> Unit = {},
    onCancelCommentDeleteAuthorization: () -> Unit = {},
    onResetCommentDeleteState: () -> Unit = {},
    postEditState: PostEditUiState = PostEditUiState(),
    onEditPost: (PostEditRequest) -> Unit = {},
    onAuthorizePostEdit: () -> Unit = {},
    onCancelPostEditAuthorization: () -> Unit = {},
    onResetPostEditState: () -> Unit = {},
    onCheckPostEdit: () -> Unit = {},
    postDeleteState: PostDeleteUiState = PostDeleteUiState(),
    onDeletePost: (PostDeleteRequest) -> Unit = {},
    onAuthorizePostDelete: () -> Unit = {},
    onCancelPostDeleteAuthorization: () -> Unit = {},
    onResetPostDeleteState: () -> Unit = {},
    onCheckPostDelete: () -> Unit = {},
    postManageState: PostManageUiState = PostManageUiState(),
    onLoadPostManagement: (PostManageTarget) -> Unit = {},
    onMutatePostManagement: (PostManageMutationRequest) -> Unit = {},
    onAuthorizePostManagement: () -> Unit = {},
    onCancelPostManageAuthorization: () -> Unit = {},
    onResetPostManageState: () -> Unit = {},
) {
    var manualSortName by rememberSaveable(post.id, state.postVisitId) {
        mutableStateOf<String?>(null)
    }
    val authenticated = state.activeAccountIsAuthenticated
    val accountStableId = state.activeAccountId
    val suggestedSort = redditCommentsState.suggestedSort.takeIf {
        authenticated &&
            redditCommentsState.accountStableId == accountStableId &&
            redditCommentsState.postId == post.id
    }
    val resolvedSort = resolveCommentSort(
        manualSort = manualSortName?.let { name -> RedditCommentSort.valueOf(name) },
        useSuggestedSort = state.useSuggestedCommentSort,
        suggestedSort = suggestedSort,
    )
    val focusedFrozenSortName = rememberSaveable(
        post.id,
        state.postVisitId,
        routeFocusedCommentId,
        manualSortName,
    ) {
        resolvedSort.name
    }
    val sort = if (routeFocusedCommentId != null) {
        RedditCommentSort.valueOf(focusedFrozenSortName)
    } else {
        resolvedSort
    }
    var sortMenu by remember(post.id) { mutableStateOf(false) }
    // UIPOST03: keyed on the post, so another post in the same host (the
    // user workspace list-detail) opens at its top, not at the last post's
    // scroll position.
    val listState = rememberSaveable(post.id, saver = LazyListState.Saver) { LazyListState() }
    var editingPost by rememberSaveable(post.id, state.activeAccountId) {
        mutableStateOf(false)
    }
    var deletingPost by rememberSaveable(post.id, state.activeAccountId) {
        mutableStateOf(false)
    }
    var managingPost by rememberSaveable(post.id, state.activeAccountId) {
        mutableStateOf(false)
    }
    // ISSUE295_MODERATOR_SETS_POST_FLAIR_V1
    var managingAsModerator by rememberSaveable(post.id, state.activeAccountId) {
        mutableStateOf(false)
    }
    LaunchedEffect(post.id, state.postVisitId, state.activeAccountId) {
        if (state.consumePostEditRequest(post.id)) {
            onResetPostEditState()
            editingPost = true
        }
        if (state.consumePostDeleteRequest(post.id)) {
            onResetPostDeleteState()
            deletingPost = true
        }
        val asModerator = state.postManageRequestedAsModerator
        if (state.consumePostManageRequest(post.id)) {
            onResetPostManageState()
            managingAsModerator = asModerator
            managingPost = true
        }
    }
    var editingCommentId by rememberSaveable(post.id, state.activeAccountId) {
        mutableStateOf<String?>(null)
    }
    // UIPOST02_ASK_BEFORE_REPLACING_AN_UNSENT_DRAFT_V1: the reply target the
    // user asked for while another unsent draft exists (null = the post).
    var composerConflict by remember(post.id) { mutableStateOf<CommentComposerRequest?>(null) }
    // COMPOSERAUDIT01_SIGNED_OUT_REPLIES_ASK_TO_SIGN_IN_V1 (code review 2026-11-28, owner): signed
    // out, the shipped app keeps no comment of its own, so Send did nothing; Reply asks to sign in.
    var signInToCommentVisible by rememberSaveable(post.id) { mutableStateOf(false) }
    fun openComposer(comment: Comment?) {
        if (!state.commentsCanBeWritten) {
            signInToCommentVisible = true
            return
        }
        if (!state.openCommentComposer(post, comment)) {
            composerConflict = CommentComposerRequest(comment)
        }
    }
    var deletingCommentId by rememberSaveable(post.id, state.activeAccountId) {
        mutableStateOf<String?>(null)
    }
    var inlineMediaEditBlocked by rememberSaveable(post.id, state.activeAccountId) {
        mutableStateOf(false)
    }
    val focusedCommentId = routeFocusedCommentId
    val localContentRevision = state.localContentRevision
    val liveStateMatches = authenticated &&
        redditCommentsState.matches(accountStableId, post.id, sort)
    // ISSUE22_AUTHOR_AVATAR_BATCH_LOOKUP_V1
    // Resolve comment author avatars for every network-loaded page of this
    // thread; already-known authors are skipped inside the state.
    val commentAuthorFullnames = redditCommentsState.authorFullnames
    LaunchedEffect(liveStateMatches, commentAuthorFullnames) {
        if (!liveStateMatches || commentAuthorFullnames.isEmpty()) return@LaunchedEffect
        val before = commentAuthorFullnames.keys.count { author -> state.avatarUriForAuthor(author) != null }
        state.ensureAuthorAvatars(commentAuthorFullnames)
        val after = commentAuthorFullnames.keys.count { author -> state.avatarUriForAuthor(author) != null }
        uiDebugLog(
            "subshell-issue22",
            "author-avatars post=${post.id} authors=${commentAuthorFullnames.size} known_before=$before known_after=$after",
        )
    }
    val liveStatusVisible = authenticated && (
        !liveStateMatches ||
            (
                redditCommentsState.loading &&
                    redditCommentsState.comments.isEmpty()
                ) ||
            (
                redditCommentsState.fullDiscussionLoading &&
                    !redditCommentsState.fullDiscussionLoaded
                ) ||
            (
                redditCommentsState.failureKind != null &&
                    redditCommentsState.failedMoreNodeId == null
                ) ||
            redditCommentsState.comments.isEmpty()
        )
    val pinnedCommentFailure =
        authenticated &&
            liveStateMatches &&
            !redditCommentsState.loading &&
            redditCommentsState.failureKind != null &&
            redditCommentsState.failedMoreNodeId == null &&
            redditCommentsState.comments.isNotEmpty()
    // UIPOST03_ONE_LIVE_STATUS_ROW_VALUE_V1: the status row is emitted only
    // without a pinned comment failure; every lazy-list index counts the same.
    val liveStatusRowVisible = liveStatusVisible && !pinnedCommentFailure
    val degradedCommentsPresentation = if (pinnedCommentFailure) {
        redditCommentsState.failureKind.let { failureKind ->
            redditCommentsErrorPresentation(
                failureKind = failureKind,
                details = redditCommentsState.failureDetails,
                retryable = redditCommentsState.failureRetryable,
                showingCachedContent = true,
            )
        }
    } else {
        null
    }
    ReportViewportError(
        scopeKey = "post-comments:${post.id}:$sort",
        presentation = degradedCommentsPresentation,
        failureDetails = redditCommentsState.failureDetails,
        // AUDIT298C_BANNER_RETRY_KEEPS_THE_LINKED_COMMENT_V1: like pull to
        // refresh and the status row, a thread opened from a comment link
        // reloads with that comment; the plain thread need not hold it.
        onRetry = if (degradedCommentsPresentation != null) {
            {
                val linked = focusedCommentId
                if (linked != null) {
                    onRefreshRedditCommentsPreservingFocusedTarget(accountStableId, post.id, sort, linked)
                } else {
                    onRetryRedditComments(accountStableId, post.id, sort)
                }
            }
        } else {
            null
        },
    )
    val sessionComments = commentsForPostSession(
        post = post,
        accountStableId = accountStableId,
        authenticated = authenticated,
        redditCommentsState = redditCommentsState,
        repositoryComments = { state.commentsForPost(post) },
        sort = sort,
    )
    val sortedComments = remember(
        post.id,
        sort,
        localContentRevision,
        redditCommentsState.contentRevision,
        sessionComments,
    ) {
        if (authenticated) {
            sessionComments
        } else {
            when (sort) {
                RedditCommentSort.BEST -> sessionComments
                RedditCommentSort.TOP ->
                    sessionComments.sortedByDescending(Comment::score)
                RedditCommentSort.NEW -> sessionComments.reversed()
                RedditCommentSort.CONTROVERSIAL -> sessionComments
                RedditCommentSort.OLD ->
                    sessionComments.sortedWith(
                        compareBy<Comment> { it.createdEpochSeconds ?: Long.MAX_VALUE }
                            .thenBy { it.id },
                    )
            }
        }
    }
    var viewportSortedComments by remember(
        post.id,
        state.postVisitId,
        accountStableId,
        focusedCommentId,
        sort.name,
    ) {
        mutableStateOf(sortedComments)
    }
    var viewportContentRevision by remember(
        post.id,
        state.postVisitId,
        accountStableId,
        focusedCommentId,
        sort.name,
    ) {
        mutableStateOf(redditCommentsState.contentRevision)
    }
    // UIPOST05: rebuilt only when the list changes, not on every recomposition;
    // rows read this set instead of searching the session-wide list.
    val collapsedCommentIds by remember(state) {
        derivedStateOf { state.collapsedCommentIds.toSet() }
    }
    val mainCommentRows = remember(viewportSortedComments, collapsedCommentIds) {
        visibleCommentRows(
            comments = viewportSortedComments,
            collapsedCommentIds = collapsedCommentIds,
        )
    }
    val duplicateViewportRowKeys = remember(viewportSortedComments, collapsedCommentIds) {
        duplicateVisibleCommentRowKeys(
            comments = viewportSortedComments,
            collapsedCommentIds = collapsedCommentIds,
        )
    }
    LaunchedEffect(post.id, duplicateViewportRowKeys) {
        if (duplicateViewportRowKeys.isNotEmpty()) {
            Log.e(
                COMMENT_NAV_LOG_TAG,
                "phase=duplicate_comment_identity post=${post.id} count=${duplicateViewportRowKeys.size} keys=${duplicateViewportRowKeys.sorted().joinToString(",")}",
            )
        }
    }
    val branchRailVisualByCommentId = remember(viewportSortedComments, mainCommentRows) {
        commentBranchRailVisualByCommentId(
            comments = viewportSortedComments,
            visibleRows = mainCommentRows,
        )
    }
    val parentConnectorVisualByCommentId = remember(viewportSortedComments, mainCommentRows) {
        commentParentConnectorVisualByCommentId(
            comments = viewportSortedComments,
            visibleRows = mainCommentRows,
        )
    }
    val latestSortedComments by rememberUpdatedState(sortedComments)
    val latestCommentRows by rememberUpdatedState(mainCommentRows)
    val latestRedditCommentsState by rememberUpdatedState(redditCommentsState)
    val latestLiveStatusVisible by rememberUpdatedState(liveStatusRowVisible)
    val latestLoadCachedRedditComments by rememberUpdatedState(onLoadCachedRedditComments)
    val latestRefreshPreservingTarget by rememberUpdatedState(
        onRefreshRedditCommentsPreservingFocusedTarget,
    )
    val latestLoadFocusedRedditComment by rememberUpdatedState(onLoadFocusedRedditComment)
    val latestLoadMoreRedditComments by rememberUpdatedState(onLoadMoreRedditComments)

    // COMPOSER14_COMMENT_EDIT_KEPT_V1: while an edit is open, a comment that
    // briefly leaves the loaded thread (refresh, reload, sort) keeps its last
    // copy, so the editor and the text typed in it stay.
    val editingCommentMemory = remember(editingCommentId) { EditingCommentMemory() }
    val editingComment = editingCommentMemory.keep(
        editingCommentId?.let(sortedComments::findCommentById),
    )
    val deletingComment = deletingCommentId?.let(sortedComments::findCommentById)
    val editingCommentHasUnsupportedInlineMedia = editingComment?.let { comment ->
        commentContainsUnsupportedEditableInlineMedia(
            body = comment.body,
            hasLocalMedia = comment.localMediaUri != null,
        )
    } == true
    val focusedTransactionKey = remember(
        post.id,
        focusedCommentId,
        state.postVisitId,
        accountStableId,
        sort.name,
    ) {
        focusedCommentId?.let { targetId ->
            "${post.id}|$targetId|${state.postVisitId}|$accountStableId|${sort.name}"
        }
    }

    var focusedLandingVerifiedId by rememberSaveable(
        post.id,
        state.postVisitId,
        accountStableId,
        sort.name,
        focusedCommentId,
    ) {
        mutableStateOf<String?>(null)
    }
    var focusedLandingFailedReason by rememberSaveable(
        post.id,
        state.postVisitId,
        accountStableId,
        sort.name,
        focusedCommentId,
    ) {
        mutableStateOf<String?>(null)
    }
    var focusedArrivalPulseGeneration by rememberSaveable(
        post.id,
        state.postVisitId,
        accountStableId,
        sort.name,
        focusedCommentId,
    ) {
        mutableIntStateOf(0)
    }
    var focusedArrivalPulsePlayed by rememberSaveable(
        post.id,
        state.postVisitId,
        accountStableId,
        sort.name,
        focusedCommentId,
    ) {
        mutableIntStateOf(0)
    }
    var focusedOpeningIndicatorVisible by remember(
        post.id,
        state.postVisitId,
        focusedCommentId,
    ) {
        mutableStateOf(false)
    }
    // UIPOST05: true while the focused-comment anchor corrects the list
    // itself, so that scroll is not mistaken for the reader's.
    val focusedAnchorCorrection = remember(post.id) { booleanArrayOf(false) }
    var focusedUserOwnsScroll by rememberSaveable(
        post.id,
        state.postVisitId,
        accountStableId,
        focusedCommentId,
        sort.name,
    ) {
        mutableStateOf(
            FocusedCommentScrollOwnershipRegistry.isUserOwned(focusedTransactionKey),
        )
    }
    var commentHydrationGestureGeneration by remember(
        post.id,
        state.postVisitId,
        focusedCommentId,
        sort.name,
    ) {
        mutableIntStateOf(0)
    }
    var commentHydrationBudget by remember(
        post.id,
        state.postVisitId,
        focusedCommentId,
        sort.name,
    ) {
        mutableIntStateOf(0)
    }
    // ISSUE94_FAILED_NODES_WAIT_FOR_RETRY_V1: the coordinator keeps only the
    // last failed node, so with two failing nodes on screen automatic loading
    // alternated A, B, A … without pause (offline, 429). Every node that failed
    // here waits for its Retry row or a reload of the thread.
    var failedMoreNodeIds by remember(
        post.id,
        state.postVisitId,
        accountStableId,
        sort.name,
    ) {
        mutableStateOf(emptySet<String>())
    }
    LaunchedEffect(redditCommentsState.failedMoreNodeId, liveStateMatches) {
        val failed = redditCommentsState.failedMoreNodeId
        if (liveStateMatches && failed != null) failedMoreNodeIds = failedMoreNodeIds + failed
    }
    LaunchedEffect(redditCommentsState.loading) {
        if (redditCommentsState.loading) failedMoreNodeIds = emptySet()
    }
    var pendingHydrationCommit by remember(
        post.id,
        state.postVisitId,
        focusedCommentId,
        sort.name,
        // AUDIT298C_THE_FENCE_BELONGS_TO_ITS_ACCOUNT_V1: a fence from another
        // account held every later load back (its revision was ahead).
        accountStableId,
    ) {
        mutableStateOf<CommentHydrationCommitFence?>(null)
    }

    // AUDIT298C_RECREATION_DOES_NOT_LAND_AGAIN_V1: saved, so comments that
    // loaded into the thread before a recreation are not "new" after it.
    var hydrationMaterializedCommentIds by rememberSaveable(
        post.id,
        state.postVisitId,
        focusedCommentId,
        sort.name,
        saver = listSaver(
            save = { ids -> ids.value.toList() },
            restore = { ids -> mutableStateOf(ids.toSet()) },
        ),
    ) {
        mutableStateOf<Set<String>>(emptySet())
    }
    var hydrationContinuityRevision by remember(
        post.id,
        state.postVisitId,
        focusedCommentId,
        sort.name,
    ) {
        mutableStateOf<Long?>(null)
    }
    var hydrationTargetVisibleBeforeCommit by remember(
        post.id,
        state.postVisitId,
        focusedCommentId,
        sort.name,
    ) {
        mutableStateOf(false)
    }
    val density = LocalDensity.current
    val focusedOffsetTolerancePx = with(density) {
        FOCUSED_COMMENT_OFFSET_TOLERANCE_DP.dp.roundToPx()
    }
    val addCommentVisible = state.localMutationsAllowed || state.activeAccountIsAuthenticated
    LaunchedEffect(
        authenticated,
        accountStableId,
        post.id,
        sort,
        state.postVisitId,
        focusedCommentId,
    ) {
        if (authenticated && focusedCommentId == null) {
            onRetryRedditComments(accountStableId, post.id, sort)
        }
    }

    // AUDIT298C_EVERY_SCROLL_ARMS_THE_PREFETCH_V1 (audit 2026-11-12): only a
    // finger drag armed the prefetch budget; a jump, Find, the next-comment
    // button or an accessibility scroll moved the list without it, and the
    // nodes it passed loaded on screen. The list resting at a new row arms it too.
    LaunchedEffect(
        post.id,
        state.postVisitId,
        focusedCommentId,
        sort.name,
    ) {
        // The row the list rests on: a jump without animation toggles
        // isScrollInProgress within one frame, so "scroll ended" was missed.
        snapshotFlow { listState.firstVisibleItemIndex to listState.isScrollInProgress }
            .filter { (_, scrolling) -> !scrolling }
            .map { (firstVisible, _) -> firstVisible }
            .distinctUntilChanged()
            .drop(1)
            .collect {
                if (commentHydrationBudget < COMMENT_AUTO_HYDRATION_MAX_PER_USER_GESTURE) {
                    commentHydrationBudget = COMMENT_AUTO_HYDRATION_MAX_PER_USER_GESTURE
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=hydration_scroll_end_armed post=${post.id} budget=$commentHydrationBudget",
                    )
                }
            }
    }

    LaunchedEffect(
        post.id,
        state.postVisitId,
        focusedCommentId,
        sort.name,
    ) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                commentHydrationGestureGeneration += 1
                commentHydrationBudget = COMMENT_AUTO_HYDRATION_MAX_PER_USER_GESTURE
                uiDebugLog(
                    COMMENT_NAV_LOG_TAG,
                    "phase=hydration_gesture_armed post=${post.id} generation=$commentHydrationGestureGeneration budget=$commentHydrationBudget",
                )
                if (focusedCommentId != null && !focusedUserOwnsScroll) {
                    FocusedCommentScrollOwnershipRegistry.markUserOwned(focusedTransactionKey)
                    focusedUserOwnsScroll = true
                    focusedOpeningIndicatorVisible = false
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=anchor_released post=${post.id} target=$focusedCommentId reason=user_drag",
                    )
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=focused_scroll_ownership post=${post.id} target=$focusedCommentId visit=${state.postVisitId} tx=${focusedTransactionKey ?: "none"}",
                    )
                }
            }
        }
    }

    // AUDIT298C_EVERY_TREE_CHANGE_HOLDS_THE_READING_ROW_V1: called in the same
    // step that replaces the rows, so the request applies in the measure that
    // shows them. While a comment link holds its comment (landing, or the
    // hold after it until the reader scrolls) that hold owns the position.
    fun holdReadingRow(
        rowsBefore: List<CommentViewportRow>,
        rowsAfter: List<CommentViewportRow>,
        reason: String,
    ) {
        if (focusedCommentId != null && focusedLandingFailedReason == null && !focusedUserOwnsScroll) return
        val layout = listState.layoutInfo
        val header = layout.visibleItemsInfo.firstOrNull { item -> item.key == COMMENT_CONTROLS_ITEM_KEY }
        val anchor = commentReadingAnchor(
            visibleItems = layout.visibleItemsInfo.map { item ->
                CommentViewportVisibleItem(
                    key = item.key.toString(),
                    lazyIndex = item.index,
                    offsetPx = item.offset,
                    sizePx = item.size,
                )
            },
            oldRows = rowsBefore,
            newRows = rowsAfter,
            readingTopPx = commentReadingTopPx(
                viewportStartOffset = layout.viewportStartOffset,
                headerBottomPx = header?.let { it.offset + it.size },
            ),
            headerKey = COMMENT_CONTROLS_ITEM_KEY,
        ) ?: return
        val index = commentHydrationAnchorIndexAfter(anchor, rowsBefore, rowsAfter)
        if (index < 0) return
        listState.requestScrollToItem(index = index, scrollOffset = -anchor.offsetPx)
        uiDebugLog(
            COMMENT_NAV_LOG_TAG,
            "phase=reading_row_held post=${post.id} reason=$reason anchor=${anchor.key} before=${anchor.lazyIndex} after=$index offset=${anchor.offsetPx}",
        )
    }

    LaunchedEffect(
        sortedComments,
        redditCommentsState.contentRevision,
        redditCommentsState.loadingMoreNodeId,
        redditCommentsState.failedMoreNodeId,
        pendingHydrationCommit,
    ) {
        val fence = pendingHydrationCommit
        if (fence == null) {
            if (
                viewportSortedComments != sortedComments ||
                viewportContentRevision != redditCommentsState.contentRevision
            ) {
                // AUDIT298C_EVERY_TREE_CHANGE_HOLDS_THE_READING_ROW_V1: a tree
                // change waits until the list is at rest (a fling is not cut
                // short by rows moving under it) and then holds the row being
                // read; a new state restarts this effect and waits again.
                if (listState.isScrollInProgress) {
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=tree_commit_waits_for_rest post=${post.id} revision=${redditCommentsState.contentRevision}",
                    )
                    snapshotFlow { listState.isScrollInProgress }.first { scrolling -> !scrolling }
                }
                val rowsBefore = latestCommentRows
                val rowsAfter = visibleCommentRows(sortedComments, collapsedCommentIds)
                // LOWUI8_LANDING_LOADS_ARE_NOT_NEW_V1 (OCB-320): while a comment
                // link lands, its own loads (target more nodes, the canonical
                // tree) commit here without a fence; what they bring in is
                // hidden content, as for a hydration, not new comments.
                if (
                    focusedCommentId != null &&
                    focusedLandingVerifiedId != focusedCommentId &&
                    viewportSortedComments.isNotEmpty()
                ) {
                    val landingIds = commentHydrationMaterializedCommentIds(
                        previousViewportComments = viewportSortedComments,
                        hydratedComments = sortedComments,
                    )
                    if (landingIds.isNotEmpty()) {
                        hydrationMaterializedCommentIds = hydrationMaterializedCommentIds + landingIds
                    }
                }
                holdReadingRow(rowsBefore, rowsAfter, "tree_commit")
                viewportSortedComments = sortedComments
                viewportContentRevision = redditCommentsState.contentRevision
            }
            return@LaunchedEffect
        }

        if (
            redditCommentsState.loadingMoreNodeId == null &&
            redditCommentsState.failedMoreNodeId == fence.moreNodeId
        ) {
            uiDebugLog(
                COMMENT_NAV_LOG_TAG,
                "phase=hydration_commit_release post=${post.id} node=${fence.moreNodeId} reason=load_failed revision=${redditCommentsState.contentRevision}",
            )
            holdReadingRow(latestCommentRows, visibleCommentRows(sortedComments, collapsedCommentIds), "load_failed")
            viewportSortedComments = sortedComments
            viewportContentRevision = redditCommentsState.contentRevision
            pendingHydrationCommit = null
            return@LaunchedEffect
        }

        if (
            redditCommentsState.contentRevision <= fence.sourceContentRevision ||
            redditCommentsState.loadingMoreNodeId != null
        ) {
            return@LaunchedEffect
        }

        val moreKey = "more:${fence.moreNodeId}"
        fun moreNodeVisible(): Boolean = listState.layoutInfo.visibleItemsInfo.any { item ->
            item.key.toString() == moreKey
        }

        // ISSUE110_ONE_HYDRATION_PATH_V1: every hydration (automatic or a
        // Retry) publishes once nobody scrolls, also while its row is on
        // screen; stable lazy-list keys keep the viewport still. The manual
        // path (wait until the row left the screen, then restore a captured
        // anchor) had no caller left but Retry, which it made spin.
        val initiallyScrolling = listState.isScrollInProgress
        if (initiallyScrolling) {
            uiDebugLog(
                COMMENT_NAV_LOG_TAG,
                "phase=hydration_commit_deferred post=${post.id} node=${fence.moreNodeId} reason=user_scroll revision=${redditCommentsState.contentRevision} gesture=${fence.gestureGeneration}",
            )
        }

        while (pendingHydrationCommit == fence) {
            snapshotFlow { listState.isScrollInProgress }
                .first { scrolling -> !scrolling }
            withFrameNanos { }

            if (
                pendingHydrationCommit == fence &&
                commentHydrationCommitCanPublish(
                    fence = fence,
                    currentContentRevision = redditCommentsState.contentRevision,
                    loadingMoreNodeId = redditCommentsState.loadingMoreNodeId,
                    failedMoreNodeId = redditCommentsState.failedMoreNodeId,
                    scrollInProgress = listState.isScrollInProgress,
                )
            ) {
                val materializedIds = commentHydrationMaterializedCommentIds(
                    previousViewportComments = viewportSortedComments,
                    hydratedComments = sortedComments,
                )
                if (materializedIds.isNotEmpty()) {
                    hydrationMaterializedCommentIds =
                        hydrationMaterializedCommentIds + materializedIds
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=hydration_materialized_ids post=${post.id} node=${fence.moreNodeId} count=${materializedIds.size} revision=${redditCommentsState.contentRevision}",
                    )
                }
                hydrationTargetVisibleBeforeCommit = focusedCommentViewportRowIndex(
                    rows = mainCommentRows,
                    focusedCommentId = focusedCommentId,
                ) >= 0
                val appliedRevision = redditCommentsState.contentRevision
                // ISSUE298_ROWS_LOADING_ABOVE_THE_READER_STAY_ABOVE_V1 (#298): hold
                // the row the reader came from, in the same frame as the new rows.
                val rowsBefore = latestCommentRows
                val rowsAfter = visibleCommentRows(
                    comments = sortedComments,
                    collapsedCommentIds = collapsedCommentIds,
                )
                val anchor = commentHydrationAnchor(
                    visibleItems = listState.layoutInfo.let { layout ->
                        layout.visibleItemsInfo.map { item ->
                            CommentViewportVisibleItem(
                                key = item.key.toString(),
                                lazyIndex = item.index,
                                offsetPx = item.offset,
                                sizePx = (
                                    minOf(item.offset + item.size, layout.viewportEndOffset) -
                                        maxOf(item.offset, layout.viewportStartOffset)
                                    ).coerceAtLeast(0),
                            )
                        }
                    },
                    oldRows = rowsBefore,
                    newRows = rowsAfter,
                    focusedKey = focusedCommentId?.let { id -> "comment:$id" },
                    holdBelow = fence.reachedFromBelow,
                )
                viewportSortedComments = sortedComments
                viewportContentRevision = appliedRevision
                hydrationContinuityRevision = appliedRevision
                pendingHydrationCommit = null
                if (anchor != null) {
                    val anchorIndex = commentHydrationAnchorIndexAfter(
                        anchor = anchor,
                        oldRows = rowsBefore,
                        newRows = rowsAfter,
                    )
                    if (anchorIndex >= 0) {
                        listState.requestScrollToItem(index = anchorIndex, scrollOffset = -anchor.offsetPx)
                    }
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=hydration_anchor_kept post=${post.id} node=${fence.moreNodeId} anchor=${anchor.key} before=${anchor.lazyIndex} after=$anchorIndex offset=${anchor.offsetPx}",
                    )
                } else {
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=hydration_anchor_compose post=${post.id} node=${fence.moreNodeId} rowsBefore=${rowsBefore.size} rowsAfter=${rowsAfter.size}",
                    )
                }
                uiDebugLog(
                    COMMENT_NAV_LOG_TAG,
                    "phase=hydration_commit_applied post=${post.id} node=${fence.moreNodeId} revision=$viewportContentRevision scrollInProgress=false placeholderVisible=${moreNodeVisible()} materialized=${materializedIds.size} targetVisibleBefore=$hydrationTargetVisibleBeforeCommit",
                )
                return@LaunchedEffect
            }
        }
    }

    // ISSUE109_FAILED_LANDING_SAYS_SO_V1: a landing that could not reach its
    // comment showed the thread from the top without a word; it now says so,
    // and Retry runs the landing again (the generation is an effect key).
    var focusedLandingRetryGeneration by remember(focusedTransactionKey) { mutableIntStateOf(0) }
    val focusedLandingFailurePresentation =
        if (focusedCommentId != null && focusedLandingFailedReason != null && !focusedUserOwnsScroll) {
            ErrorPresentation(
                kind = ErrorPresentationKind.DEGRADED,
                title = stringResource(R.string.feed_couldn_t_find_this_comment),
                message = stringResource(R.string.all_it_may_have_been_removed_or_the),
                primaryAction = ErrorAction(ErrorActionKind.RETRY, stringResource(R.string.all_retry)),
            )
        } else {
            null
        }
    ReportViewportError(
        scopeKey = "focused-comment:${post.id}",
        presentation = focusedLandingFailurePresentation,
        // COMMENTDIAG01_FAILURE_DETAILS_REACH_THE_REPORT_V1: a load failure
        // keeps its details; a target the loaded thread does not show is local.
        failureDetails = redditCommentsState.failureDetails.takeIf { redditCommentsState.failureKind != null }
            ?: FailureDetails(retryable = true, localKind = LocalFailureKind.VALIDATION),
        onRetry = if (focusedLandingFailurePresentation != null) {
            {
                focusedLandingFailedReason = null
                focusedLandingRetryGeneration += 1
            }
        } else {
            null
        },
    )

    LaunchedEffect(focusedTransactionKey, focusedUserOwnsScroll, focusedLandingRetryGeneration) {
        val transaction = focusedTransactionKey ?: return@LaunchedEffect
        val targetId = focusedCommentId ?: return@LaunchedEffect
        if (
            focusedUserOwnsScroll ||
            FocusedCommentScrollOwnershipRegistry.isUserOwned(transaction)
        ) {
            focusedUserOwnsScroll = true
            focusedOpeningIndicatorVisible = false
            uiDebugLog(
                COMMENT_NAV_LOG_TAG,
                "phase=transaction_skipped post=${post.id} target=$targetId reason=user_scroll_owned visit=${state.postVisitId} tx=$transaction",
            )
            return@LaunchedEffect
        }
        // AUDIT298C_RECREATION_DOES_NOT_LAND_AGAIN_V1: the verified landing is
        // saved; after the activity is recreated (dark mode, font size) the
        // effect runs again only to keep holding the comment: no second
        // arrival pulse, no second read receipt.
        val landingResumed =
            focusedLandingVerifiedId == targetId && focusedLandingRetryGeneration == 0
        if (!landingResumed) focusedLandingVerifiedId = null
        focusedLandingFailedReason = null
        focusedOpeningIndicatorVisible = false

        uiDebugLog(
            COMMENT_NAV_LOG_TAG,
            "phase=transaction_start post=${post.id} target=$targetId sort=${sort.apiValue} visit=${state.postVisitId} tx=$transaction",
        )
        uiDebugLog(
            COMMENT_NAV_LOG_TAG,
            "phase=screen_entry post=${post.id} target=$targetId projected=${state.focusedCommentId ?: "none"} visit=${state.postVisitId}",
        )

        coroutineScope {
            val openingJob = launch {
                delay(FOCUSED_COMMENT_OPENING_INDICATOR_DELAY_MS)
                if (
                    focusedLandingVerifiedId != targetId &&
                    focusedLandingFailedReason == null
                ) {
                    focusedOpeningIndicatorVisible = true
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=opening_indicator_show post=${post.id} target=$targetId visit=${state.postVisitId} tx=$transaction",
                    )
                }
            }
            suspend fun targetPresent(): Boolean {
                val current = latestRedditCommentsState
                return if (authenticated) {
                    focusedCommentTargetMatchesQuery(
                        stateMatchesTargetQuery = current.matches(
                            accountStableId,
                            post.id,
                            sort,
                        ),
                        targetPresent = current.comments.findCommentById(targetId) != null,
                    )
                } else {
                    latestSortedComments.findCommentById(targetId) != null
                }
            }

            fun focusedCommentRequestInFlight(current: RedditCommentsUiState): Boolean =
                current.matches(accountStableId, post.id, sort) &&
                    (current.loading || current.loadingMoreNodeId != null)

            var focusedAnchorFraction = FOCUSED_COMMENT_NORMAL_ANCHOR_FRACTION
            var focusedAnchorPolicyLocked = false

            // AUDIT298C_RETRY_DOES_NOT_REUSE_THE_OLD_FAILURE_V1: `requestedFrom`
            // is the state the screen showed when the request was made; until
            // a newer one is drawn, its failure is not this request's answer
            // (Retry after a failed landing failed again at once on it).
            suspend fun awaitStateAdvance(
                previousRevision: Long,
                timeoutMs: Long = FOCUSED_COMMENT_ACQUIRE_STEP_TIMEOUT_MS,
                requestedFrom: RedditCommentsUiState? = null,
            ): Boolean = withTimeoutOrNull(timeoutMs) {
                while (true) {
                    val current = latestRedditCommentsState
                    val completed = focusedCommentStateAdvanceCompleted(
                        previousRevision = previousRevision,
                        stateMatchesTargetQuery = current.matches(
                            accountStableId,
                            post.id,
                            sort,
                        ),
                        loading = current.loading,
                        loadingMoreNodeId = current.loadingMoreNodeId,
                        contentRevision = current.contentRevision,
                        hasFailure = current.failureKind != null,
                        failedMoreNodeId = current.failedMoreNodeId,
                        failureIsFresh = requestedFrom == null || current !== requestedFrom,
                    )
                    if (completed) {
                        return@withTimeoutOrNull targetPresent()
                    }
                    delay(FOCUSED_COMMENT_STATE_POLL_MS)
                }
                false
            } ?: false

            suspend fun positionTargetInCurrentLayout(): Pair<Int, androidx.compose.foundation.lazy.LazyListItemInfo>? =
                withTimeoutOrNull(FOCUSED_COMMENT_MATERIALIZE_TIMEOUT_MS) {
                    var attempt = 0
                    var waitingForProjectedIndexLogged = false
                    while (attempt < FOCUSED_COMMENT_LAYOUT_IDENTITY_MAX_PASSES) {
                        val requestedIndex = focusedCommentLazyListIndex(
                            rows = latestCommentRows,
                            focusedCommentId = targetId,
                            addCommentVisible = addCommentVisible,
                            liveStatusVisible = latestLiveStatusVisible,
                        )
                        if (requestedIndex < 0) {
                            if (!waitingForProjectedIndexLogged) {
                                uiDebugLog(
                                    COMMENT_NAV_LOG_TAG,
                                    "phase=layout_identity_wait post=${post.id} target=$targetId reason=projected_index_missing",
                                )
                                waitingForProjectedIndexLogged = true
                            }
                            delay(FOCUSED_COMMENT_STATE_POLL_MS)
                            continue
                        }
                        waitingForProjectedIndexLogged = false
                        attempt += 1
                        val beforeLayout = listState.layoutInfo
                        val requestOffset = focusedCommentRequestScrollOffsetPx(
                            viewportStartOffset = beforeLayout.viewportStartOffset,
                            viewportEndOffset = beforeLayout.viewportEndOffset,
                            anchorFraction = focusedAnchorFraction,
                        )
                        listState.scrollToItem(
                            index = requestedIndex,
                            scrollOffset = requestOffset,
                        )
                        withFrameNanos { }

                        val currentIndex = focusedCommentLazyListIndex(
                            rows = latestCommentRows,
                            focusedCommentId = targetId,
                            addCommentVisible = addCommentVisible,
                            liveStatusVisible = latestLiveStatusVisible,
                        )
                        val layout = listState.layoutInfo
                        val targetItem = layout.visibleItemsInfo.firstOrNull { info ->
                            info.key == "comment:$targetId"
                        }
                        val keyAtCurrentIndex = layout.visibleItemsInfo
                            .firstOrNull { info -> info.index == currentIndex }
                            ?.key
                            ?.toString()
                        val identityMatches = focusedCommentLayoutIdentityMatches(
                            focusedCommentId = targetId,
                            expectedIndex = currentIndex,
                            observedTargetIndex = targetItem?.index,
                            observedKeyAtExpectedIndex = keyAtCurrentIndex,
                        )
                        uiDebugLog(
                            COMMENT_NAV_LOG_TAG,
                            "phase=layout_identity post=${post.id} target=$targetId attempt=$attempt requestedIndex=$requestedIndex currentIndex=$currentIndex targetIndex=${targetItem?.index ?: -1} keyAtCurrent=${keyAtCurrentIndex ?: "none"} requestOffset=$requestOffset match=$identityMatches",
                        )
                        if (identityMatches && targetItem != null) {
                            if (!focusedAnchorPolicyLocked) {
                                focusedAnchorFraction = focusedCommentLandingAnchorFraction(
                                    itemSizePx = targetItem.size,
                                    viewportStartOffset = layout.viewportStartOffset,
                                    viewportEndOffset = layout.viewportEndOffset,
                                )
                                focusedAnchorPolicyLocked = true
                                uiDebugLog(
                                    COMMENT_NAV_LOG_TAG,
                                    "phase=anchor_policy post=${post.id} target=$targetId fraction=$focusedAnchorFraction itemSize=${targetItem.size} viewportSize=${layout.viewportEndOffset - layout.viewportStartOffset}",
                                )
                            }
                            return@withTimeoutOrNull currentIndex to targetItem
                        }
                        delay(FOCUSED_COMMENT_STATE_POLL_MS)
                    }
                    null
                }

            try {
                if (targetPresent()) {
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=acquire_memory_hit post=${post.id} target=$targetId",
                    )
                } else if (authenticated) {
                    val beforeCacheState = latestRedditCommentsState
                    val beforeCacheRevision = focusedCommentAcquireBaselineRevision(
                        stateMatchesTargetQuery = beforeCacheState.matches(
                            accountStableId,
                            post.id,
                            sort,
                        ),
                        contentRevision = beforeCacheState.contentRevision,
                    )
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=acquire_cache_start post=${post.id} target=$targetId sort=${sort.apiValue}",
                    )
                    latestLoadCachedRedditComments(accountStableId, post.id, sort)
                    awaitStateAdvance(beforeCacheRevision)
                    if (targetPresent()) {
                        uiDebugLog(
                            COMMENT_NAV_LOG_TAG,
                            "phase=acquire_cache_hit post=${post.id} target=$targetId",
                        )
                    }
                }

                var locatorRequested = false
                if (!targetPresent() && authenticated) {
                    locatorRequested = true
                    val currentState = latestRedditCommentsState
                    val beforeRevision = focusedCommentAcquireBaselineRevision(
                        stateMatchesTargetQuery = currentState.matches(
                            accountStableId,
                            post.id,
                            sort,
                        ),
                        contentRevision = currentState.contentRevision,
                    )
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=locator_request post=${post.id} target=$targetId sort=${sort.apiValue}",
                    )
                    latestLoadFocusedRedditComment(
                        accountStableId,
                        post.id,
                        sort,
                        targetId,
                    )
                    awaitStateAdvance(beforeRevision, requestedFrom = currentState)
                }

                val blockedMoreNodeIds = linkedSetOf<String>()
                var acquireSteps = 0
                var inFlightWaitRanOut = false
                while (!targetPresent() && acquireSteps < FOCUSED_COMMENT_MAX_ACQUIRE_STEPS) {
                    val currentState = latestRedditCommentsState
                    // ISSUE109_LANDING_WAITS_FOR_THE_REQUEST_IN_FLIGHT_V1: a step's
                    // 2.5 s ran out while Reddit was still answering (mobile data),
                    // the loop gave up and the late answer was never used; a
                    // request for this thread that is still running is waited
                    // for (up to FOCUSED_COMMENT_IN_FLIGHT_WAIT_MS; once a wait
                    // runs out, no more waiting).
                    if (
                        authenticated &&
                        !inFlightWaitRanOut &&
                        focusedCommentRequestInFlight(currentState)
                    ) {
                        awaitStateAdvance(
                            previousRevision = -1L,
                            timeoutMs = FOCUSED_COMMENT_IN_FLIGHT_WAIT_MS,
                        )
                        inFlightWaitRanOut = focusedCommentRequestInFlight(latestRedditCommentsState)
                        continue
                    }
                    acquireSteps += 1
                    val currentComments = latestSortedComments
                    val moreNode = targetPendingMoreCommentNode(
                        comments = currentComments,
                        focusedCommentId = targetId,
                        loadingMoreNodeId = currentState.loadingMoreNodeId,
                        blockedMoreNodeIds = blockedMoreNodeIds,
                    )
                    if (
                        authenticated &&
                        moreNode != null &&
                        currentState.matches(accountStableId, post.id, sort) &&
                        !currentState.loading &&
                        currentState.loadingMoreNodeId == null
                    ) {
                        val beforeRevision = currentState.contentRevision
                        uiDebugLog(
                            COMMENT_NAV_LOG_TAG,
                            "phase=hydrate_target_node post=${post.id} target=$targetId node=${moreNode.id}",
                        )
                        val started = latestLoadMoreRedditComments(
                            accountStableId,
                            post.id,
                            sort,
                            moreNode.id,
                        )
                        // OCB581_REFUSED_LOAD_IS_NOT_AWAITED_V1: a refused load
                        // changes nothing, so waiting 2.5 s for it (and asking
                        // again, up to 8 times while scrolling is locked) only
                        // delayed the outcome; the node is done for this landing.
                        if (!started) {
                            blockedMoreNodeIds += moreNode.id
                            continue
                        }
                        awaitStateAdvance(beforeRevision, requestedFrom = currentState)
                        if (latestRedditCommentsState.failedMoreNodeId == moreNode.id) {
                            blockedMoreNodeIds += moreNode.id
                        }
                        continue
                    }
                    if (authenticated && !locatorRequested) {
                        locatorRequested = true
                        val beforeRevision = focusedCommentAcquireBaselineRevision(
                            stateMatchesTargetQuery = currentState.matches(
                                accountStableId,
                                post.id,
                                sort,
                            ),
                            contentRevision = currentState.contentRevision,
                        )
                        uiDebugLog(
                            COMMENT_NAV_LOG_TAG,
                            "phase=locator_request post=${post.id} target=$targetId sort=${sort.apiValue}",
                        )
                        latestLoadFocusedRedditComment(
                            accountStableId,
                            post.id,
                            sort,
                            targetId,
                        )
                        awaitStateAdvance(beforeRevision, requestedFrom = currentState)
                        continue
                    }
                    break
                }

                if (!targetPresent()) {
                    focusedLandingFailedReason = if (authenticated) {
                        latestRedditCommentsState.failureKind?.name?.lowercase()
                            ?: "target_not_materialized"
                    } else {
                        "target_unavailable_offline"
                    }
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=landing_failed post=${post.id} target=$targetId reason=$focusedLandingFailedReason",
                    )
                    return@coroutineScope
                }

                val targetAncestors = commentAncestorIdsForTargets(
                    comments = latestSortedComments,
                    targetIds = setOf(targetId),
                )
                state.revealNewCommentPaths(
                    ancestorIds = targetAncestors + targetId,
                    siblingBranchIds = emptySet(),
                    manuallyCollapsedIds = emptySet(),
                )

                val rowReady = withTimeoutOrNull(FOCUSED_COMMENT_MATERIALIZE_TIMEOUT_MS) {
                    while (focusedCommentViewportRowIndex(latestCommentRows, targetId) < 0) {
                        delay(FOCUSED_COMMENT_STATE_POLL_MS)
                    }
                    true
                } ?: false
                if (!rowReady) {
                    focusedLandingFailedReason = "target_row_not_visible"
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=landing_failed post=${post.id} target=$targetId reason=$focusedLandingFailedReason",
                    )
                    return@coroutineScope
                }

                val initialFocusedListIndex = focusedCommentLazyListIndex(
                    rows = latestCommentRows,
                    focusedCommentId = targetId,
                    addCommentVisible = addCommentVisible,
                    liveStatusVisible = latestLiveStatusVisible,
                )
                if (initialFocusedListIndex < 0) {
                    focusedLandingFailedReason = "target_index_missing"
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=landing_failed post=${post.id} target=$targetId reason=$focusedLandingFailedReason",
                    )
                    return@coroutineScope
                }

                val targetComment = latestSortedComments.findCommentById(targetId)
                uiDebugLog(
                    COMMENT_NAV_LOG_TAG,
                    "phase=target_materialized post=${post.id} target=$targetId index=$initialFocusedListIndex author=${targetComment?.author ?: "unknown"} bodyLength=${targetComment?.body?.length ?: -1}",
                )
                // AUDIT298C_RECREATION_DOES_NOT_LAND_AGAIN_V1: after a
                // recreation the thread on screen is already the canonical one
                // with what loaded since; refreshing it again threw that away
                // (the replies under the comment changed on the Pixel).
                if (authenticated && !landingResumed) {
                    val beforeRefreshState = latestRedditCommentsState
                    val canonicalWasReady = beforeRefreshState.fullDiscussionLoaded
                    val beforeRefreshRevision = focusedCommentAcquireBaselineRevision(
                        stateMatchesTargetQuery = beforeRefreshState.matches(
                            accountStableId,
                            post.id,
                            sort,
                        ),
                        contentRevision = beforeRefreshState.contentRevision,
                    )
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=full_discussion_start post=${post.id} target=$targetId cached=$canonicalWasReady revision=$beforeRefreshRevision",
                    )
                    latestRefreshPreservingTarget(
                        accountStableId,
                        post.id,
                        sort,
                        targetId,
                    )
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=canonical_stabilization_wait post=${post.id} target=$targetId",
                    )
                    val canonicalSettled = withTimeoutOrNull(
                        FOCUSED_COMMENT_CANONICAL_STABILIZE_TIMEOUT_MS,
                    ) {
                        while (true) {
                            val current = latestRedditCommentsState
                            val refreshCompleted =
                                current.matches(accountStableId, post.id, sort) &&
                                    !current.fullDiscussionLoading &&
                                    (
                                        current.contentRevision > beforeRefreshRevision ||
                                            current.failureKind != null
                                        )
                            if (refreshCompleted) {
                                return@withTimeoutOrNull current.fullDiscussionLoaded
                            }
                            delay(FOCUSED_COMMENT_STATE_POLL_MS)
                        }
                        false
                    } ?: false
                    withFrameNanos { }
                    val canonicalState = latestRedditCommentsState
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=canonical_stabilization_settled post=${post.id} target=$targetId ready=$canonicalSettled revision=${canonicalState.contentRevision} failure=${canonicalState.failureKind?.name?.lowercase() ?: "none"}",
                    )
                    if (
                        canonicalState.matches(accountStableId, post.id, sort) &&
                        canonicalState.fullDiscussionLoaded
                    ) {
                        val canonicalComments = canonicalState.comments
                        val canonicalTargetPresent =
                            canonicalComments.findCommentById(targetId) != null
                        val projectedBeforeCommit = focusedCommentViewportRowIndex(
                            rows = latestCommentRows,
                            focusedCommentId = targetId,
                        )
                        if (canonicalTargetPresent) {
                            val canonicalFocusedPathIds = commentFocusedPathIds(
                                comments = canonicalComments,
                                focusedCommentId = targetId,
                            )
                            state.revealNewCommentPaths(
                                ancestorIds = canonicalFocusedPathIds,
                                siblingBranchIds = emptySet(),
                                manuallyCollapsedIds = emptySet(),
                            )
                            viewportSortedComments = canonicalComments
                            viewportContentRevision = canonicalState.contentRevision
                            withFrameNanos { }
                            val projectedAfterCommit = focusedCommentViewportRowIndex(
                                rows = latestCommentRows,
                                focusedCommentId = targetId,
                            )
                            uiDebugLog(
                                COMMENT_NAV_LOG_TAG,
                                "phase=canonical_target_continuity post=${post.id} target=$targetId raw=true revision=${canonicalState.contentRevision} projectedBefore=$projectedBeforeCommit projectedAfter=$projectedAfterCommit pathSize=${canonicalFocusedPathIds.size}",
                            )
                        } else {
                            Log.e(
                                COMMENT_NAV_LOG_TAG,
                                "phase=canonical_target_tree_lost post=${post.id} target=$targetId revision=${canonicalState.contentRevision} projectedBefore=$projectedBeforeCommit",
                            )
                        }
                    }
                }
                val positionedTarget = positionTargetInCurrentLayout()
                if (positionedTarget == null) {
                    focusedLandingFailedReason = "target_layout_identity_not_verified"
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=landing_failed post=${post.id} target=$targetId reason=$focusedLandingFailedReason",
                    )
                    return@coroutineScope
                }
                var focusedListIndex = positionedTarget.first
                uiDebugLog(
                    COMMENT_NAV_LOG_TAG,
                    "phase=coarse_position post=${post.id} target=$targetId index=$focusedListIndex offset=${positionedTarget.second.offset}",
                )

                var verified = false
                var lastErrorPx = Int.MAX_VALUE
                for (pass in 0 until FOCUSED_COMMENT_OFFSET_MAX_PASSES) {
                    var layout = listState.layoutInfo
                    var currentTargetItem = layout.visibleItemsInfo.firstOrNull { info ->
                        info.key == "comment:$targetId"
                    }
                    if (currentTargetItem == null || currentTargetItem.index != focusedListIndex) {
                        val repositioned = positionTargetInCurrentLayout() ?: break
                        focusedListIndex = repositioned.first
                        currentTargetItem = repositioned.second
                        layout = listState.layoutInfo
                    }
                    val verifiedTargetItem = currentTargetItem
                    lastErrorPx = focusedCommentOffsetDeltaPx(
                        itemOffset = verifiedTargetItem.offset,
                        viewportStartOffset = layout.viewportStartOffset,
                        viewportEndOffset = layout.viewportEndOffset,
                        anchorFraction = focusedAnchorFraction,
                    )
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=target_geometry post=${post.id} target=$targetId pass=$pass offset=${verifiedTargetItem.offset} size=${verifiedTargetItem.size} viewportStart=${layout.viewportStartOffset} viewportEnd=${layout.viewportEndOffset} anchorFraction=$focusedAnchorFraction error=$lastErrorPx",
                    )
                    if (
                        focusedCommentOffsetVerified(
                            itemOffset = verifiedTargetItem.offset,
                            viewportStartOffset = layout.viewportStartOffset,
                            viewportEndOffset = layout.viewportEndOffset,
                            tolerancePx = focusedOffsetTolerancePx,
                            anchorFraction = focusedAnchorFraction,
                        )
                    ) {
                        verified = true
                        break
                    }
                    val consumedPx = listState.scrollBy(lastErrorPx.toFloat())
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=center_adjust post=${post.id} target=$targetId pass=$pass requested=$lastErrorPx consumed=${consumedPx.toInt()}",
                    )
                    if (
                        kotlin.math.abs(consumedPx) < 0.5f &&
                        focusedCommentBoundaryConstrainedLandingVerified(
                            itemOffset = verifiedTargetItem.offset,
                            itemSize = verifiedTargetItem.size,
                            viewportStartOffset = layout.viewportStartOffset,
                            viewportEndOffset = layout.viewportEndOffset,
                            requestedDeltaPx = lastErrorPx,
                            canScrollBackward = listState.canScrollBackward,
                            canScrollForward = listState.canScrollForward,
                        )
                    ) {
                        verified = true
                        uiDebugLog(
                            COMMENT_NAV_LOG_TAG,
                            "phase=landing_constrained post=${post.id} target=$targetId error=$lastErrorPx",
                        )
                        break
                    }
                    delay(FOCUSED_COMMENT_STATE_POLL_MS)
                }

                if (!verified) {
                    val layout = listState.layoutInfo
                    val currentItem = layout.visibleItemsInfo.firstOrNull { info ->
                        info.key == "comment:$targetId"
                    }
                    val currentExpectedIndex = focusedCommentLazyListIndex(
                        rows = latestCommentRows,
                        focusedCommentId = targetId,
                        addCommentVisible = addCommentVisible,
                        liveStatusVisible = latestLiveStatusVisible,
                    )
                    val keyAtExpectedIndex = layout.visibleItemsInfo
                        .firstOrNull { info -> info.index == currentExpectedIndex }
                        ?.key
                        ?.toString()
                    if (
                        currentItem != null &&
                        focusedCommentLayoutIdentityMatches(
                            focusedCommentId = targetId,
                            expectedIndex = currentExpectedIndex,
                            observedTargetIndex = currentItem.index,
                            observedKeyAtExpectedIndex = keyAtExpectedIndex,
                        ) &&
                        focusedCommentOffsetVerified(
                            itemOffset = currentItem.offset,
                            viewportStartOffset = layout.viewportStartOffset,
                            viewportEndOffset = layout.viewportEndOffset,
                            tolerancePx = focusedOffsetTolerancePx,
                            anchorFraction = focusedAnchorFraction,
                        )
                    ) {
                        verified = true
                        lastErrorPx = focusedCommentOffsetDeltaPx(
                            itemOffset = currentItem.offset,
                            viewportStartOffset = layout.viewportStartOffset,
                            viewportEndOffset = layout.viewportEndOffset,
                            anchorFraction = focusedAnchorFraction,
                        )
                    }
                }

                if (!verified) {
                    focusedLandingFailedReason = "target_offset_not_verified"
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=landing_failed post=${post.id} target=$targetId reason=$focusedLandingFailedReason error=$lastErrorPx",
                    )
                    return@coroutineScope
                }

                focusedLandingVerifiedId = targetId
                focusedOpeningIndicatorVisible = false
                if (landingResumed) {
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=landing_resumed post=${post.id} target=$targetId",
                    )
                } else {
                    focusedArrivalPulseGeneration += 1
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=landing_verified post=${post.id} target=$targetId anchorFraction=$focusedAnchorFraction error=$lastErrorPx",
                    )
                    onFocusedCommentLandingVerified(targetId)
                    uiDebugLog(
                        COMMENT_NAV_LOG_TAG,
                        "phase=arrival_pulse post=${post.id} target=$targetId",
                    )
                }

                snapshotFlow {
                    val layout = listState.layoutInfo
                    val item = layout.visibleItemsInfo.firstOrNull { info ->
                        info.key == "comment:$targetId"
                    }
                    Triple(
                        item?.offset,
                        layout.viewportStartOffset,
                        layout.viewportEndOffset,
                    )
                }.collect { (itemOffset, viewportStart, viewportEnd) ->
                    if (focusedUserOwnsScroll) return@collect
                    if (itemOffset == null) {
                        val currentIndex = focusedCommentLazyListIndex(
                            rows = latestCommentRows,
                            focusedCommentId = targetId,
                            addCommentVisible = addCommentVisible,
                            liveStatusVisible = latestLiveStatusVisible,
                        )
                        if (currentIndex >= 0) {
                            val rematerializeRequestOffset =
                                focusedCommentRequestScrollOffsetPx(
                                    viewportStartOffset = viewportStart,
                                    viewportEndOffset = viewportEnd,
                                    anchorFraction = focusedAnchorFraction,
                                )
                            uiDebugLog(
                                COMMENT_NAV_LOG_TAG,
                                "phase=anchor_rematerialize post=${post.id} target=$targetId index=$currentIndex requestOffset=$rematerializeRequestOffset",
                            )
                            listState.requestScrollToItem(
                                index = currentIndex,
                                scrollOffset = rematerializeRequestOffset,
                            )
                        }
                        return@collect
                    }
                    val deltaPx = focusedCommentOffsetDeltaPx(
                        itemOffset = itemOffset,
                        viewportStartOffset = viewportStart,
                        viewportEndOffset = viewportEnd,
                        anchorFraction = focusedAnchorFraction,
                    )
                    if (abs(deltaPx) > focusedOffsetTolerancePx) {
                        focusedAnchorCorrection[0] = true
                        val consumedPx = try {
                            listState.scrollBy(deltaPx.toFloat())
                        } finally {
                            focusedAnchorCorrection[0] = false
                        }
                        uiDebugLog(
                            COMMENT_NAV_LOG_TAG,
                            "phase=anchor_preserved post=${post.id} target=$targetId error=$deltaPx consumed=${consumedPx.toInt()}",
                        )
                    }
                }
            } finally {
                openingJob.cancel()
                focusedOpeningIndicatorVisible = false
            }
        }
    }
    val focusedBootstrapGate = focusedCommentId != null &&
        focusedLandingVerifiedId != focusedCommentId &&
        focusedLandingFailedReason == null &&
        !focusedUserOwnsScroll
    val focusedAnchorOwned = focusedCommentId != null &&
        focusedLandingFailedReason == null &&
        !focusedUserOwnsScroll
    // AUDIT298C_LANDING_SPACE_SHRINKS_OUT_OF_SIGHT_V1 (audit 2026-11-12): the
    // space below a linked comment (60% of the screen, so a comment near the
    // end can sit at its reading line) vanished on the first drag, and a
    // reader at the end of the thread saw the list snap by up to 0.6 screen.
    // While the link holds, the part of the space on screen is tracked; after
    // that it is the space's height and only shrinks, as it leaves the screen.
    var focusedLandingSpaceKeptPx by rememberSaveable(
        post.id,
        state.postVisitId,
        focusedCommentId,
        sort.name,
    ) {
        mutableIntStateOf(0)
    }
    // AUDIT298C_POSITION_IS_SAVED_BY_KEY_V1 (audit 2026-11-12): the saved
    // position was a lazy index and offset only; restored after process death
    // or on return to the post onto a thread that was still empty or had
    // changed, it clamped or pointed at another comment. The row being read
    // is saved by key with its offset, and once that key is in the rows again
    // the list goes back to it (unless a comment link owns the position, or
    // the reader scrolled first).
    var savedReadingRowKey by rememberSaveable(post.id) { mutableStateOf<String?>(null) }
    var savedReadingRowOffset by rememberSaveable(post.id) { mutableIntStateOf(0) }
    var readingRowRestorePending by remember(post.id) { mutableStateOf(savedReadingRowKey != null) }
    // The thread has arrived: rows shown and nothing for this post still loading.
    val latestRowsSettled by rememberUpdatedState(
        mainCommentRows.isNotEmpty() &&
            (
                !authenticated ||
                    (liveStateMatches && !redditCommentsState.loading && redditCommentsState.loadingMoreNodeId == null)
                ),
    )
    LaunchedEffect(post.id) {
        snapshotFlow {
            // An empty thread (a reload in progress) has no row to read: the
            // last saved row is kept for when it is back.
            if (readingRowRestorePending || listState.isScrollInProgress || latestCommentRows.isEmpty()) {
                null
            } else {
                val layout = listState.layoutInfo
                val header = layout.visibleItemsInfo.firstOrNull { item -> item.key == COMMENT_CONTROLS_ITEM_KEY }
                commentReadingRowToSave(
                    visibleItems = layout.visibleItemsInfo.map { item ->
                        CommentViewportVisibleItem(item.key.toString(), item.index, item.offset, item.size)
                    },
                    readingTopPx = commentReadingTopPx(
                        viewportStartOffset = layout.viewportStartOffset,
                        headerBottomPx = header?.let { it.offset + it.size },
                    ),
                    headerKey = COMMENT_CONTROLS_ITEM_KEY,
                )?.let { item -> item.key to item.offsetPx } ?: ("" to 0)
            }
        }.collect { saved ->
            if (saved == null) return@collect
            savedReadingRowKey = saved.first.takeIf { key -> key.isNotEmpty() }
            savedReadingRowOffset = saved.second
        }
    }
    LaunchedEffect(post.id, readingRowRestorePending) {
        if (!readingRowRestorePending) return@LaunchedEffect
        val key = savedReadingRowKey
        if (key == null || focusedCommentId != null) {
            readingRowRestorePending = false
            return@LaunchedEffect
        }
        val outcome = withTimeoutOrNull(READING_ROW_RESTORE_WAIT_MS) {
            snapshotFlow {
                when {
                    listState.isScrollInProgress -> "reader_scrolled"
                    latestCommentRows.any { row -> row.key == key } -> "found"
                    latestRowsSettled -> "gone"
                    else -> null
                }
            }.first { result -> result != null }
        } ?: "timeout"
        if (outcome == "found") {
            val index = commentViewportLazyListIndex(
                rows = latestCommentRows,
                rowKey = key,
                addCommentVisible = addCommentVisible,
                liveStatusVisible = latestLiveStatusVisible,
            )
            val shownAtIndex = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { item -> item.key == key }
            if (index >= 0 && shownAtIndex?.offset != savedReadingRowOffset) {
                listState.scrollToItem(index = index, scrollOffset = -savedReadingRowOffset)
            }
            // After a restart the images above are not loaded yet; when they
            // grow, Compose holds the first visible row's top and the saved
            // row moves down (600 px on the Pixel). The row is held at its
            // place while the screen settles, until the reader scrolls.
            var corrections = 0
            withTimeoutOrNull(READING_ROW_SETTLE_MS) {
                snapshotFlow {
                    listState.isScrollInProgress to listState.layoutInfo.visibleItemsInfo
                        .firstOrNull { item -> item.key == key }?.offset
                }.first { (scrolling, offset) ->
                    if (scrolling) return@first true
                    if (offset != null && offset != savedReadingRowOffset) {
                        val now = commentViewportLazyListIndex(
                            rows = latestCommentRows,
                            rowKey = key,
                            addCommentVisible = addCommentVisible,
                            liveStatusVisible = latestLiveStatusVisible,
                        )
                        if (now >= 0) {
                            listState.requestScrollToItem(index = now, scrollOffset = -savedReadingRowOffset)
                            corrections += 1
                        }
                    }
                    false
                }
            }
            uiDebugLog(
                COMMENT_NAV_LOG_TAG,
                "phase=reading_row_settled post=${post.id} key=$key corrections=$corrections",
            )
        }
        uiDebugLog(
            COMMENT_NAV_LOG_TAG,
            "phase=reading_row_restore post=${post.id} key=$key offset=$savedReadingRowOffset outcome=$outcome",
        )
        readingRowRestorePending = false
    }
    val latestFocusedAnchorOwned by rememberUpdatedState(focusedAnchorOwned)
    LaunchedEffect(post.id, state.postVisitId, focusedCommentId, sort) {
        if (focusedCommentId == null) return@LaunchedEffect
        snapshotFlow {
            val layout = listState.layoutInfo
            layout.visibleItemsInfo
                .firstOrNull { item -> item.key == FOCUSED_COMMENT_LANDING_SPACE_KEY }
                ?.let { item -> focusedLandingSpaceOnScreenPx(item.offset, item.size, layout.viewportEndOffset) }
                ?: 0
        }.collect { onScreen ->
            val kept = focusedLandingSpaceToKeepPx(
                anchorOwned = latestFocusedAnchorOwned,
                keptPx = focusedLandingSpaceKeptPx,
                onScreenPx = onScreen,
            )
            if (kept != focusedLandingSpaceKeptPx) focusedLandingSpaceKeptPx = kept
        }
    }
    // COMMENTAUDIT01_THE_VISIT_BASELINE_IS_NOT_SAVED_STATE_V1 (review 2026-11-23): the baseline
    // (up to 50 000 ids, ~390 000 characters in a megathread) was rememberSaveable state, which
    // Android writes into the saved-state Bundle when the app goes to the background
    // (TransactionTooLargeException). The state holds it per visit; a configuration change keeps
    // it, a process death starts the visit from the stored history.
    val visitBaseline = remember(post.id, state.postVisitId, accountStableId) {
        state.commentVisitBaselineForVisit(accountStableId, post.id, state.postVisitId)
    }
    val currentCommentIds = remember(viewportSortedComments) {
        knownCommentIds(viewportSortedComments)
    }
    val newIds = remember(
        state.highlightNewComments,
        visitBaseline,
        currentCommentIds,
        hydrationMaterializedCommentIds,
    ) {
        if (state.highlightNewComments) {
            newCommentIds(visitBaseline, currentCommentIds) - hydrationMaterializedCommentIds
        } else {
            emptySet()
        }
    }
    var manuallyCollapsedIdsToken by rememberSaveable(post.id, state.postVisitId) {
        mutableStateOf("")
    }
    // COMMENTAUDIT01_A_VISIT_THAT_SHOWED_NO_THREAD_IS_NOT_RECORDED_V1 (review 2026-11-23): a load
    // that failed with nothing on screen was recorded as "saw no comments", and the next visit
    // marked the whole thread new.
    val visitCanBeRecorded = !authenticated || (
        liveStateMatches &&
            !redditCommentsState.loading &&
            !(redditCommentsState.failureKind != null && currentCommentIds.isEmpty())
        )
    LaunchedEffect(
        accountStableId,
        post.id,
        currentCommentIds,
        visitCanBeRecorded,
    ) {
        if (visitCanBeRecorded) {
            state.recordCommentVisit(accountStableId, post.id, currentCommentIds)
        }
    }
    LaunchedEffect(
        viewportSortedComments,
        newIds,
        manuallyCollapsedIdsToken,
        focusedCommentId,
        hydrationMaterializedCommentIds,
    ) {
        if (newIds.isEmpty()) return@LaunchedEffect
        val manuallyCollapsedIds = decodeCommentIdToken(manuallyCollapsedIdsToken)
        val ancestorIds = commentAncestorIdsForTargets(viewportSortedComments, newIds)
        val autoExpandedAncestorIds = ancestorIds
            .filterTo(linkedSetOf()) { id ->
                id in state.collapsedCommentIds && id !in manuallyCollapsedIds
            }
        val focusedProtectedPathIds = commentFocusedPathIds(
            comments = viewportSortedComments,
            focusedCommentId = focusedCommentId,
        )
        val siblingBranchesToCollapse = commentSiblingBranchesToCollapse(
            comments = viewportSortedComments,
            targetIds = newIds,
            autoExpandedAncestorIds = autoExpandedAncestorIds,
        ) - focusedProtectedPathIds
        uiDebugLog(
            COMMENT_NAV_LOG_TAG,
            "phase=new_comment_reveal post=${post.id} new=${newIds.size} hydrationExcluded=${hydrationMaterializedCommentIds.size} collapseCandidates=${siblingBranchesToCollapse.size} focusedProtected=${focusedProtectedPathIds.size}",
        )
        // AUDIT298C_EVERY_TREE_CHANGE_HOLDS_THE_READING_ROW_V1: unfolding new
        // comments and folding their siblings changes rows above the reader
        // too; it waits for rest and holds the row being read.
        if (listState.isScrollInProgress) {
            snapshotFlow { listState.isScrollInProgress }.first { scrolling -> !scrolling }
        }
        val rowsBefore = latestCommentRows
        state.revealNewCommentPaths(
            ancestorIds = ancestorIds,
            siblingBranchIds = siblingBranchesToCollapse,
            manuallyCollapsedIds = manuallyCollapsedIds,
        )
        holdReadingRow(
            rowsBefore,
            visibleCommentRows(viewportSortedComments, state.collapsedCommentIds.toSet()),
            "new_comment_reveal",
        )
    }
    LaunchedEffect(
        hydrationContinuityRevision,
        mainCommentRows,
        collapsedCommentIds,
        focusedCommentId,
    ) {
        val revision = hydrationContinuityRevision ?: return@LaunchedEffect
        val targetId = focusedCommentId ?: run {
            hydrationContinuityRevision = null
            return@LaunchedEffect
        }
        if (!hydrationTargetVisibleBeforeCommit) {
            hydrationContinuityRevision = null
            return@LaunchedEffect
        }
        withFrameNanos { }
        val targetVisibleAfter = focusedCommentViewportRowIndex(
            rows = latestCommentRows,
            focusedCommentId = targetId,
        ) >= 0
        val targetAncestorIds = commentAncestorIdsForTargets(
            comments = viewportSortedComments,
            targetIds = setOf(targetId),
        )
        val collapsedTargetAncestors = targetAncestorIds.intersect(state.collapsedCommentIds)
        uiDebugLog(
            COMMENT_NAV_LOG_TAG,
            "phase=hydration_target_continuity post=${post.id} target=$targetId revision=$revision before=true after=$targetVisibleAfter collapsedAncestors=${collapsedTargetAncestors.size}",
        )
        if (!targetVisibleAfter) {
            Log.e(
                COMMENT_NAV_LOG_TAG,
                "phase=hydration_target_projection_lost post=${post.id} target=$targetId revision=$revision collapsedAncestors=${collapsedTargetAncestors.joinToString(",")}",
            )
        }
        hydrationContinuityRevision = null
    }
    val toggleComment: (String) -> Unit = { id ->
        val manuallyCollapsedIds = decodeCommentIdToken(manuallyCollapsedIdsToken).toMutableSet()
        if (id in state.collapsedCommentIds) {
            manuallyCollapsedIds.remove(id)
        } else {
            manuallyCollapsedIds.add(id)
        }
        manuallyCollapsedIdsToken = encodeCommentIdToken(manuallyCollapsedIds)
        state.toggleComment(id)
    }
    val loadMore: (Comment, Boolean) -> Unit = { moreNode, userInitiated ->
        if (redditCommentsState.fullDiscussionLoaded) {
            if (userInitiated) failedMoreNodeIds = failedMoreNodeIds - moreNode.id
            if (userInitiated && !focusedUserOwnsScroll) {
                // LOWUI8_RETRY_RECORDS_SCROLL_OWNERSHIP_V1 (OCB-321): recorded in
                // the registry like a drag, so a lost saveable state cannot pull
                // the reader back to the linked comment.
                if (focusedCommentId != null) {
                    FocusedCommentScrollOwnershipRegistry.markUserOwned(focusedTransactionKey)
                }
                focusedUserOwnsScroll = true
                uiDebugLog(
                    COMMENT_NAV_LOG_TAG,
                    "phase=anchor_released post=${post.id} target=${focusedCommentId ?: "none"} reason=retry_more",
                )
            }
            val layout = listState.layoutInfo
            // ISSUE298_MORE_LOADS_FROM_THE_END_THE_READER_COMES_FROM_V1 (#298)
            val reachedFromBelow = commentMoreNodeReachedFromBelow(
                visibleItems = layout.visibleItemsInfo.map { item ->
                    CommentViewportVisibleItem(
                        key = item.key.toString(),
                        lazyIndex = item.index,
                        offsetPx = item.offset,
                        sizePx = (
                            minOf(item.offset + item.size, layout.viewportEndOffset) -
                                maxOf(item.offset, layout.viewportStartOffset)
                            ).coerceAtLeast(0),
                    )
                },
                moreLazyIndex = commentViewportLazyListIndex(
                    rows = latestCommentRows,
                    rowKey = "more:${moreNode.id}",
                    addCommentVisible = addCommentVisible,
                    liveStatusVisible = latestLiveStatusVisible,
                ),
                focusedKey = focusedCommentId?.let { id -> "comment:$id" },
            )
            val fromEnd = reachedFromBelow && onLoadMoreRedditCommentsFromEnd != null
            if (pendingHydrationCommit == null) {
                val moreKey = "more:${moreNode.id}"
                val moreVisible = layout.visibleItemsInfo.any { item ->
                    item.key.toString() == moreKey
                }
                // ISSUE110_REPLIES_RETRY_PUBLISHES_IN_VIEW_V1: a Retry is
                // published like automatic loading, while its row is on
                // screen (stable keys keep the viewport still); the manual
                // path waited for the row to leave the screen and spun.
                pendingHydrationCommit = CommentHydrationCommitFence(
                    moreNodeId = moreNode.id,
                    sourceContentRevision = viewportContentRevision,
                    gestureGeneration = commentHydrationGestureGeneration,
                    reachedFromBelow = reachedFromBelow,
                    userInitiated = userInitiated,
                )
                uiDebugLog(
                    COMMENT_NAV_LOG_TAG,
                    "phase=hydration_commit_fence post=${post.id} node=${moreNode.id} revision=$viewportContentRevision gesture=$commentHydrationGestureGeneration userInitiated=$userInitiated placeholderVisible=$moreVisible",
                )
            }
            uiDebugLog(
                COMMENT_NAV_LOG_TAG,
                "phase=inline_hydration_start post=${post.id} node=${moreNode.id} remaining=${moreNode.moreCount} automatic=${!userInitiated} gesture=$commentHydrationGestureGeneration budget=$commentHydrationBudget fromEnd=$fromEnd",
            )
            // AUDIT298C_SMALL_NODES_LOAD_TOGETHER_V1: small nodes near it come along
            // (from their start; not for a load from below or a Retry).
            val together = if (!fromEnd && !userInitiated && onLoadMoreRedditCommentsTogether != null) {
                commentSmallNodesNear(
                    rows = latestCommentRows,
                    visibleKeys = layout.visibleItemsInfo.mapTo(HashSet()) { item -> item.key.toString() },
                    moreNodeId = moreNode.id,
                    excludedIds = failedMoreNodeIds + listOfNotNull(redditCommentsState.failedMoreNodeId),
                )
            } else {
                emptyList()
            }
            if (together.isNotEmpty()) {
                uiDebugLog(
                    COMMENT_NAV_LOG_TAG,
                    "phase=hydration_together post=${post.id} node=${moreNode.id} with=${together.joinToString(",")}",
                )
            }
            val started = when {
                fromEnd ->
                    onLoadMoreRedditCommentsFromEnd(accountStableId, post.id, sort, moreNode.id)
                together.isNotEmpty() && onLoadMoreRedditCommentsTogether != null ->
                    onLoadMoreRedditCommentsTogether(accountStableId, post.id, sort, listOf(moreNode.id) + together)
                else -> onLoadMoreRedditComments(
                    accountStableId,
                    post.id,
                    sort,
                    moreNode.id,
                )
            }
            // AUDIT298C_LOADING_ROW_STAYS_QUIET_V1: a node reached from below no
            // longer grows into "Loading replies…", so nothing is held here (the
            // request it used stopped a fling when Find started a load).
            // OCB581_REFUSED_LOAD_IS_NOT_AWAITED_V1: the fence set above waits
            // for an answer a refused load never sends; it would hold every
            // later hydration back.
            if (!started && pendingHydrationCommit?.moreNodeId == moreNode.id) {
                pendingHydrationCommit = null
            }
        }
    }

    if (managingPost) {
        PostManageScreen(
            post = post,
            state = state,
            manageState = postManageState,
            onLoad = onLoadPostManagement,
            onMutate = onMutatePostManagement,
            onAuthorize = onAuthorizePostManagement,
            onCancelAuthorization = onCancelPostManageAuthorization,
            onReset = onResetPostManageState,
            onClose = {
                managingPost = false
                managingAsModerator = false
                onResetPostManageState()
            },
            modifier = modifier,
            asModerator = managingAsModerator,
        )
        return
    }

    if (editingPost) {
        PostEditScreen(
            post = post,
            state = state,
            editState = postEditState,
            onSubmitEdit = onEditPost,
            onAuthorizeEdit = onAuthorizePostEdit,
            onCancelAuthorization = onCancelPostEditAuthorization,
            onResetEditState = onResetPostEditState,
            onCheckAgain = onCheckPostEdit,
            mentionSearchState = mentionSearchState,
            onSearchMentions = onSearchMentions,
            onSaved = { editedBody ->
                state.applyEditedPostBody(post.id, editedBody)
                editingPost = false
                onResetPostEditState()
            },
            onClose = {
                editingPost = false
                onResetPostEditState()
            },
            modifier = modifier,
        )
        return
    }

    LaunchedEffect(postDeleteState.phase, postDeleteState.completionRevision, deletingPost) {
        if (
            deletingPost &&
            postDeleteState.phase == PostDeletePhase.SUCCEEDED &&
            postDeleteState.matches(accountStableId, normalizePostEditFullname(post.id))
        ) {
            deletingPost = false
            onResetPostDeleteState()
            state.applyDeletedPost(post.id)
        }
    }

    if (deletingPost) {
        val postFullname = normalizePostEditFullname(post.id)
        val deleteState = if (postDeleteState.matches(accountStableId, postFullname)) {
            postDeleteState
        } else {
            PostDeleteUiState()
        }
        AlertDialog(
            // ISSUE96_CANCEL_WAITING_AUTHORIZATION_V1: closing cancels a pending
            // authorization; only deleting and checking keep the dialog.
            onDismissRequest = {
                if (!postDeleteCloseLocked(deleteState.phase)) {
                    onCancelPostDeleteAuthorization()
                    deletingPost = false
                    onResetPostDeleteState()
                }
            },
            title = {
                Text(
                    when {
                        deleteState.phase == PostDeletePhase.AUTHORIZATION_REQUIRED -> stringResource(R.string.scr_permission_required)
                        deleteState.failureKind == PostDeleteFailureKind.OUTCOME_UNKNOWN &&
                            deleteState.phase == PostDeletePhase.FAILED -> stringResource(R.string.error_write_deletion_not_confirmed)
                        else -> stringResource(R.string.all_delete_post_2)
                    },
                )
            },
            text = {
                if (deleteState.phase == PostDeletePhase.FAILED) {
                    ErrorNotice(
                        presentation = postDeleteErrorPresentation(deleteState).copy(primaryAction = null),
                        diagnosticScopeKey = "post_delete",
                        onAction = {},
                    )
                } else {
                    Text(postDeleteDialogMessage(deleteState))
                }
            },
            confirmButton = {
                when (deleteState.phase) {
                    PostDeletePhase.AUTHORIZATION_REQUIRED -> TextButton(onClick = onAuthorizePostDelete) {
                        Text(stringResource(R.string.feed_authorize))
                    }
                    PostDeletePhase.AUTHORIZING,
                    PostDeletePhase.AWAITING_CALLBACK,
                    PostDeletePhase.SENDING,
                    PostDeletePhase.CHECKING,
                    -> TextButton(onClick = {}, enabled = false) {
                        InlineProgressIndicator()
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when (deleteState.phase) {
                                PostDeletePhase.SENDING -> stringResource(R.string.all_deleting)
                                PostDeletePhase.CHECKING -> stringResource(R.string.all_checking)
                                else -> stringResource(R.string.all_authorizing)
                            },
                        )
                    }
                    PostDeletePhase.SUCCEEDED -> Unit
                    // H3_POST_DELETE_CHECK_AGAIN_READS_ONLY_V1
                    PostDeletePhase.FAILED
                    -> if (deleteState.failureKind == PostDeleteFailureKind.OUTCOME_UNKNOWN) {
                        TextButton(onClick = onCheckPostDelete) { Text(stringResource(R.string.feed_check_again)) }
                    } else {
                        PostDeleteConfirmButton(
                            deleteState = deleteState,
                            onDelete = {
                                onDeletePost(
                                    PostDeleteRequest(
                                        accountStableId = accountStableId,
                                        postFullname = postFullname,
                                        postAuthor = post.author,
                                    ),
                                )
                            },
                        )
                    }
                    PostDeletePhase.IDLE,
                    -> PostDeleteConfirmButton(
                        deleteState = deleteState,
                        onDelete = {
                            onDeletePost(
                                PostDeleteRequest(
                                    accountStableId = accountStableId,
                                    postFullname = postFullname,
                                    postAuthor = post.author,
                                ),
                            )
                        },
                    )
                }
            },
            dismissButton = {
                if (deleteState.phase != PostDeletePhase.SUCCEEDED) {
                    TextButton(
                        enabled = !postDeleteCloseLocked(deleteState.phase),
                        onClick = {
                            onCancelPostDeleteAuthorization()
                            deletingPost = false
                            onResetPostDeleteState()
                        },
                    ) { Text(stringResource(R.string.feed_cancel)) }
                }
            },
        )
    }

    if (signInToCommentVisible) {
        AlertDialog(
            onDismissRequest = { signInToCommentVisible = false },
            title = { Text(stringResource(R.string.feed_sign_in_to_comment)) },
            text = { Text(stringResource(R.string.feed_comments_need_a_reddit_account)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        signInToCommentVisible = false
                        onConnectAccount()
                    },
                ) {
                    Text(stringResource(R.string.feed_sign_in))
                }
            },
            dismissButton = {
                TextButton(onClick = { signInToCommentVisible = false }) {
                    Text(stringResource(R.string.set_cancel))
                }
            },
        )
    }

    composerConflict?.let { request ->
        val existing = state.commentComposerDraft
        AlertDialog(
            onDismissRequest = { composerConflict = null },
            title = { Text(stringResource(R.string.feed_discard_your_unsent_reply)) },
            text = {
                Text(
                    unsentCommentDraftConflictText(
                        existing = existing,
                        currentPostId = post.id,
                        writtenWithAnotherAccount = existing != null &&
                            commentDraftBelongsToAnotherAccount(existing, state.activeAccountId),
                    ).asString(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        composerConflict = null
                        state.discardCommentComposerDraft()
                        state.openCommentComposer(post, request.comment)
                    },
                ) {
                    Text(stringResource(R.string.feed_discard_and_reply))
                }
            },
            dismissButton = {
                TextButton(onClick = { composerConflict = null }) {
                    Text(stringResource(R.string.feed_keep_draft))
                }
            },
        )
    }

    if (inlineMediaEditBlocked || editingCommentHasUnsupportedInlineMedia) {
        AlertDialog(
            onDismissRequest = {
                inlineMediaEditBlocked = false
                editingCommentId = null
                onResetCommentEditState()
            },
            title = { Text(stringResource(R.string.feed_can_t_edit_this_comment_yet)) },
            text = {
                Text(
                    stringResource(R.string.all2_comments_with_media_attached_in_subshell_can),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        inlineMediaEditBlocked = false
                        editingCommentId = null
                        onResetCommentEditState()
                    },
                ) {
                    // SETTINGSAUDIT02_THE_EDIT_BLOCKED_DIALOG_BUTTON_IS_A_RESOURCE_V1
                    Text(stringResource(R.string.all_ok))
                }
            },
        )
    }

    // LOWUI8_WRITE_REFRESH_KEEPS_THE_FOCUSED_COMMENT_V1 (OCB-238): after an
    // edit or delete on a comment link, the refresh keeps the linked comment
    // (as pull-to-refresh does) unless that comment is the one deleted.
    val refreshCommentsAfterWrite: (String?) -> Unit = { deletedCommentId ->
        val focusedId = focusedCommentId
        // AUDIT298B_DELETING_THE_LINKED_REPLY_KEEPS_ITS_PARENT_V1 (owner's Pixel
        // 2026-11-12): deleting the linked comment reloaded the plain thread,
        // which does not hold the line of parents down to it, and the list
        // landed at an unrelated place with empty space below. A deleted reply
        // keeps its parent's line instead; a deleted top-level comment has none.
        val preserveId = when {
            focusedId == null -> null
            focusedId != deletedCommentId -> focusedId
            else -> commentLinkParentToKeep(sortedComments, focusedId)
        }
        if (preserveId != null) {
            onRefreshRedditCommentsPreservingFocusedTarget(accountStableId, post.id, sort, preserveId)
        } else {
            onRetryRedditComments(accountStableId, post.id, sort)
        }
    }

    LaunchedEffect(commentDeleteState.phase, commentDeleteState.completionRevision, deletingCommentId) {
        val targetId = deletingCommentId ?: return@LaunchedEffect
        if (commentDeleteState.phase == CommentDeletePhase.SUCCEEDED && commentDeleteState.matches(accountStableId, targetId)) {
            deletingCommentId = null
            onResetCommentDeleteState()
            refreshCommentsAfterWrite(targetId)
        }
    }

    if (deletingComment != null) {
        val deleteState = if (commentDeleteState.matches(accountStableId, deletingComment.id)) commentDeleteState else CommentDeleteUiState()
        AlertDialog(
            // ISSUE96_CANCEL_WAITING_AUTHORIZATION_V1
            onDismissRequest = {
                if (!commentDeleteCloseLocked(deleteState.phase)) {
                    onCancelCommentDeleteAuthorization()
                    deletingCommentId = null
                    onResetCommentDeleteState()
                }
            },
            title = {
                Text(
                    when {
                        deleteState.phase == CommentDeletePhase.AUTHORIZATION_REQUIRED ->
                            stringResource(R.string.all_permission_required)
                        deleteState.phase == CommentDeletePhase.FAILED &&
                            deleteState.failureKind ==
                                CommentDeleteFailureKind.OUTCOME_NOT_CONFIRMED ->
                            stringResource(R.string.all_deletion_not_confirmed)
                        else -> stringResource(R.string.all_delete_comment)
                    },
                )
            },
            text = {
                if (deleteState.phase == CommentDeletePhase.FAILED) {
                    ErrorNotice(
                        presentation = commentDeleteErrorPresentation(deleteState).copy(primaryAction = null),
                        diagnosticScopeKey = "comments_delete",
                        onAction = {},
                    )
                } else {
                    Text(commentDeleteDialogMessage(deleteState))
                }
            },
            confirmButton = {
                when (deleteState.phase) {
                    CommentDeletePhase.AUTHORIZATION_REQUIRED -> TextButton(onClick = onAuthorizeCommentDelete) { Text(stringResource(R.string.feed_authorize)) }
                    CommentDeletePhase.AUTHORIZING, CommentDeletePhase.AWAITING_CALLBACK, CommentDeletePhase.SENDING -> TextButton(onClick = {}, enabled = false) {
                        InlineProgressIndicator()
                        Spacer(Modifier.width(8.dp))
                        Text(if (deleteState.phase == CommentDeletePhase.SENDING) "Deleting…" else "Authorizing…")
                    }
                    CommentDeletePhase.SUCCEEDED -> Unit
                    CommentDeletePhase.IDLE -> TextButton(
                        onClick = {
                            onDeleteComment(
                                CommentDeleteRequest(
                                    accountStableId,
                                    post.id,
                                    deletingComment.id,
                                    deletingComment.author,
                                    sort,
                                ),
                            )
                        },
                    ) {
                        Text(
                            stringResource(R.string.all_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    CommentDeletePhase.FAILED -> {
                        if (
                            deleteState.failureKind ==
                            CommentDeleteFailureKind.OUTCOME_NOT_CONFIRMED
                        ) {
                            TextButton(
                                onClick = {
                                    refreshCommentsAfterWrite(deletingCommentId)
                                    deletingCommentId = null
                                    onResetCommentDeleteState()
                                },
                            ) {
                                Text(stringResource(R.string.feed_check_again))
                            }
                        } else {
                            TextButton(
                                enabled = deleteState.retryable,
                                onClick = {
                                    onDeleteComment(
                                        CommentDeleteRequest(
                                            accountStableId,
                                            post.id,
                                            deletingComment.id,
                                            deletingComment.author,
                                            sort,
                                        ),
                                    )
                                },
                            ) {
                                Text(
                                    stringResource(R.string.all_retry),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            },
            dismissButton = {
                if (deleteState.phase != CommentDeletePhase.SUCCEEDED) {
                    TextButton(
                        enabled = !commentDeleteCloseLocked(deleteState.phase),
                        onClick = {
                            onCancelCommentDeleteAuthorization()
                            deletingCommentId = null
                            onResetCommentDeleteState()
                        },
                    ) {
                        Text(
                            if (
                                deleteState.phase == CommentDeletePhase.FAILED &&
                                deleteState.failureKind ==
                                    CommentDeleteFailureKind.OUTCOME_NOT_CONFIRMED
                            ) {
                                stringResource(R.string.all_close)
                            } else {
                                stringResource(R.string.all_cancel)
                            },
                        )
                    }
                }
            },
        )
    }

    if (editingComment != null && !editingCommentHasUnsupportedInlineMedia) {
        CommentEditScreen(
            post = post,
            comment = editingComment,
            state = state,
            commentSort = sort,
            editState = commentEditState,
            onSubmitEdit = onEditComment,
            onAuthorizeEdit = onAuthorizeCommentEdit,
            onCancelAuthorization = onCancelCommentEditAuthorization,
            onResetEditState = onResetCommentEditState,
            onCheckAgain = onCheckCommentEdit,
            onSaved = {
                editingCommentId = null
                onResetCommentEditState()
                refreshCommentsAfterWrite(null)
            },
            onClose = {
                editingCommentId = null
                onResetCommentEditState()
            },
            modifier = modifier,
        )
        return
    }

    val activeCommentDraft = state.commentComposerDraft
    val activeCommentComposerVisible =
        state.commentComposerVisible && activeCommentDraft?.target?.postId == post.id

    val postListScope = rememberCoroutineScope()
    // REPLYCONTEXT01_REPLY_SCROLLS_THE_TARGET_ABOVE_THE_COMPOSER_V1: where the
    // composer starts, in the screen's list coordinates (-1 = not measured).
    var replyBoxTopInRootPx by remember { mutableIntStateOf(0) }
    var composerTopInRootPx by remember { mutableIntStateOf(-1) }
    val replyTargetCommentId = activeCommentDraft?.target?.parentCommentId
        ?.takeIf { activeCommentComposerVisible }
    val replyTargetMarginPx = with(LocalDensity.current) { 8.dp.roundToPx() }
    val commentControlsIndex = if (addCommentVisible) 3 else 2
    // ISSUE28_TOP_LEVEL_COMMENT_JUMP_V1: see TopLevelCommentJump.kt. A jump is
    // the reader's own scroll, so it releases a focused-comment anchor the way
    // a drag does; the target lands just below the stuck comment header.
    val releaseFocusedAnchorForReaderNavigation: (String) -> Unit = { reason ->
        if (focusedCommentId != null && !focusedUserOwnsScroll) {
            FocusedCommentScrollOwnershipRegistry.markUserOwned(focusedTransactionKey)
            focusedUserOwnsScroll = true
            focusedOpeningIndicatorVisible = false
            uiDebugLog(
                COMMENT_NAV_LOG_TAG,
                "phase=anchor_released post=${post.id} target=$focusedCommentId reason=$reason",
            )
        }
    }
    // UIPOST05_ANY_READER_SCROLL_RELEASES_THE_ANCHOR_V1: only a touch drag
    // released the focused-comment anchor, so TalkBack, keyboard, mouse-wheel
    // and focus scrolling were pulled back to the target. After the landing,
    // any scroll that is not the anchor's own correction releases it.
    // LOWUI8_SCROLL_RELEASE_FOLLOWS_THE_SORT_V1 (OCB-239): the landing and
    // ownership state is saved per sort; keyed on it, the collector reads and
    // releases the current sort's anchor, not the first one's.
    LaunchedEffect(post.id, state.postVisitId, focusedCommentId, sort) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (
                scrolling &&
                focusedCommentId != null &&
                focusedLandingVerifiedId == focusedCommentId &&
                !focusedAnchorCorrection[0]
            ) {
                releaseFocusedAnchorForReaderNavigation("reader_scroll")
            }
        }
    }
    // AUDIT298C_JUMPS_GO_TO_A_KEY_V1 (audit 2026-11-12): a jump, Find and the
    // posted-comment scroll went to a lazy index; rows that loaded during the
    // animation moved another row there. The row is looked up by key before
    // and after the animation, and moved below the sticky header by key.
    val scrollCommentRowBelowHeader: suspend (String) -> Unit = { rowKey ->
        fun indexNow(): Int = commentViewportLazyListIndex(
            rows = latestCommentRows,
            rowKey = rowKey,
            addCommentVisible = addCommentVisible,
            liveStatusVisible = latestLiveStatusVisible,
        )
        val listIndex = indexNow()
        if (listIndex >= 0) {
            listState.animateScrollToItem(listIndex)
            fun itemNow() = listState.layoutInfo.visibleItemsInfo.firstOrNull { visible -> visible.key == rowKey }
            var item = itemNow()
            val again = indexNow()
            if (again >= 0 && (item == null || item.index != again)) {
                uiDebugLog(
                    COMMENT_NAV_LOG_TAG,
                    "phase=jump_rows_moved post=${post.id} key=$rowKey before=$listIndex after=$again",
                )
                listState.scrollToItem(again)
                withFrameNanos { }
                item = itemNow()
            }
            val header = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { visible -> visible.key == COMMENT_CONTROLS_ITEM_KEY }
            if (header != null && item != null) {
                val hidden = header.offset + header.size - item.offset
                if (hidden > 0) listState.animateScrollBy(-hidden.toFloat())
            }
        }
    }
    // COMMENTJUMP01_THE_THREAD_SCROLLS_TO_A_POSTED_COMMENT_V1: once the comment
    // the reader just posted is in the thread, it is scrolled to just below the
    // sort header. One that does not show up (a reply under a collapsed comment,
    // a reload that failed) is given up quietly.
    val publishedComment = state.publishedComment
    LaunchedEffect(publishedComment, post.id) {
        val target = publishedComment?.takeIf { candidate -> candidate.isOn(post.id) } ?: return@LaunchedEffect
        val listIndex = withTimeoutOrNull(PUBLISHED_COMMENT_WAIT_MS) {
            snapshotFlow {
                focusedCommentLazyListIndex(
                    rows = latestCommentRows,
                    focusedCommentId = target.commentId,
                    addCommentVisible = addCommentVisible,
                    liveStatusVisible = latestLiveStatusVisible,
                )
            }.first { index -> index >= 0 }
        }
        // The target is a key of this effect: dropping it first would cancel
        // the scroll it starts.
        try {
            if (listIndex != null) scrollCommentRowBelowHeader("comment:${target.commentId}")
        } finally {
            state.consumePublishedComment(target)
        }
    }
    val jumpToTopLevelComment: (TopLevelCommentJumpDirection) -> Unit = { direction ->
        val layout = listState.layoutInfo
        val position = commentReadingPosition(
            rows = mainCommentRows,
            visibleItems = layout.visibleItemsInfo.map { item ->
                VisibleCommentListItem(key = item.key, offset = item.offset, size = item.size)
            },
            viewportStartOffset = layout.viewportStartOffset,
        )
        val target = topLevelCommentJumpTarget(mainCommentRows, position, direction)
        if (target != null) {
            releaseFocusedAnchorForReaderNavigation("top_level_jump")
            val rowKey = mainCommentRows[target].key
            postListScope.launch { scrollCommentRowBelowHeader(rowKey) }
        }
    }
    // ISSUE29_THREAD_FIND_V1: see ThreadFind.kt. The query is matched after a
    // short pause; stepping reveals collapsed ancestors of the match (and
    // forgets them as manual collapses), then lands it below the header.
    var threadFindOpen by rememberSaveable(post.id) { mutableStateOf(false) }
    var threadFindQuery by rememberSaveable(post.id) { mutableStateOf("") }
    var threadFindActiveId by rememberSaveable(post.id) { mutableStateOf<String?>(null) }
    var threadFindAppliedQuery by remember(post.id) { mutableStateOf("") }
    // THREADFINDOP01_FIND_CAN_STEP_THROUGH_OPS_COMMENTS_V1: see ThreadFind.kt.
    var threadFindOpOnly by rememberSaveable(post.id) { mutableStateOf(false) }
    val threadFindRequest = ThreadFindRequest(threadFindAppliedQuery, threadFindOpOnly)
    val threadFindActive = threadFindOpen && threadFindRequest.active
    LaunchedEffect(threadFindOpen, threadFindQuery) {
        if (!threadFindOpen) {
            threadFindAppliedQuery = ""
            return@LaunchedEffect
        }
        delay(THREAD_FIND_QUERY_DEBOUNCE_MS)
        threadFindAppliedQuery = threadFindQuery
    }
    // UIPOST05: matching projects every comment's markdown, so it runs off the
    // main thread; the previous result stays until the new one is ready.
    // The query the current matches were computed for (OCB-280).
    var threadFindMatchesQuery by remember(post.id) { mutableStateOf(ThreadFindRequest("", opOnly = false)) }
    // ISSUE281: the comments the matches were computed for.
    var threadFindMatchesComments by remember(post.id) { mutableStateOf<List<Comment>?>(null) }
    val threadFindMatches by produceState(
        initialValue = emptyList<String>(),
        viewportSortedComments,
        threadFindRequest,
    ) {
        val request = threadFindRequest
        value = if (!request.active) {
            emptyList()
        } else {
            withContext(Dispatchers.Default) {
                threadFindMatchIds(viewportSortedComments, request)
            }
        }
        threadFindMatchesQuery = request
        threadFindMatchesComments = viewportSortedComments
    }
    val threadFindActiveIndex = threadFindMatches.indexOf(threadFindActiveId)
    // LOWUI8_THREAD_FIND_SEARCH_USES_THE_TYPED_QUERY_V1 (OCB-280): the
    // keyboard's Search applies the typed query at once and steps when the
    // matches for that query are ready, not through the previous query's.
    var threadFindPendingSearch by remember(post.id) { mutableStateOf<ThreadFindRequest?>(null) }
    val threadFindGoTo: (Boolean) -> Unit = { forward ->
        threadFindStep(threadFindActiveIndex, threadFindMatches.size, forward)?.let { next ->
            val targetId = threadFindMatches[next]
            threadFindActiveId = targetId
            releaseFocusedAnchorForReaderNavigation("thread_find")
            val collapsedAncestors = commentAncestorIdsForTargets(
                comments = viewportSortedComments,
                targetIds = setOf(targetId),
            ).filter { id -> id in state.collapsedCommentIds }.toSet()
            if (collapsedAncestors.isNotEmpty()) {
                manuallyCollapsedIdsToken = encodeCommentIdToken(
                    decodeCommentIdToken(manuallyCollapsedIdsToken) - collapsedAncestors,
                )
                state.revealNewCommentPaths(
                    ancestorIds = collapsedAncestors,
                    siblingBranchIds = emptySet(),
                    manuallyCollapsedIds = emptySet(),
                )
            }
            val rowKey = "comment:$targetId"
            postListScope.launch {
                withTimeoutOrNull(2_000) {
                    snapshotFlow { latestCommentRows.indexOfFirst { row -> row.key == rowKey } }
                        .first { index -> index >= 0 }
                } ?: return@launch
                // LOWUI1_THREAD_FIND_LOOKS_UP_BY_KEY_V1 (OCB-322): the rows may have
                // changed since the index was found; the scroll looks the row up by key.
                scrollCommentRowBelowHeader(rowKey)
            }
        }
    }
    LaunchedEffect(threadFindPendingSearch, threadFindMatchesQuery) {
        val pending = threadFindPendingSearch ?: return@LaunchedEffect
        if (pending != threadFindMatchesQuery) return@LaunchedEffect
        threadFindPendingSearch = null
        threadFindGoTo(true)
    }
    val openThreadFind: () -> Unit = {
        threadFindOpen = true
        if (threadFindNeedsHeaderAtTop(listState.firstVisibleItemIndex, commentControlsIndex)) {
            releaseFocusedAnchorForReaderNavigation("thread_find")
            postListScope.launch { listState.animateScrollToItem(commentControlsIndex) }
        }
    }
    val closeThreadFind: () -> Unit = {
        threadFindOpen = false
        threadFindQuery = ""
        threadFindOpOnly = false
        threadFindActiveId = null
    }
    BackHandler(enabled = threadFindOpen, onBack = closeThreadFind)
    // ISSUE281_FIND_LOADS_THE_REST_OF_THE_THREAD_V1: see ThreadFind.kt. The
    // loads go through the same path as automatic loading (commit fence,
    // failed nodes wait for Retry), one at a time.
    var threadFindLoads by remember(post.id, state.postVisitId, sort.name) { mutableIntStateOf(0) }
    var threadFindReported by remember(post.id, state.postVisitId, sort.name) { mutableStateOf(false) }
    // COMMENTAUDIT01_A_REFUSED_LOAD_DOES_NOT_COUNT_AGAINST_THE_FIND_V1 (review 2026-11-23): a load
    // counts once it started (its node is loading), not when it was asked for; 40 refused
    // retries (~80 s) used to end the find with nothing loaded.
    var threadFindAskedNodeId by remember(post.id, state.postVisitId, sort.name) { mutableStateOf<String?>(null) }
    LaunchedEffect(redditCommentsState.loadingMoreNodeId) {
        val loading = redditCommentsState.loadingMoreNodeId ?: return@LaunchedEffect
        if (loading == threadFindAskedNodeId) {
            threadFindLoads += 1
            threadFindAskedNodeId = null
        }
    }
    LaunchedEffect(threadFindOpen, threadFindRequest) {
        if (threadFindOpen) {
            threadFindLoads = 0
            threadFindReported = false
        }
    }
    val threadFindCoverage = remember(viewportSortedComments) { threadFindCoverage(viewportSortedComments) }
    val threadFindSearching = threadFindActive &&
        authenticated &&
        liveStateMatches &&
        redditCommentsState.fullDiscussionLoaded &&
        !focusedBootstrapGate
    val threadFindNextNode = if (threadFindSearching && threadFindLoads < THREAD_FIND_MAX_LOADS) {
        threadFindNextMoreNode(viewportSortedComments, failedMoreNodeIds)
    } else {
        null
    }
    val threadFindLoadBusy = redditCommentsState.loadingMoreNodeId != null || pendingHydrationCommit != null
    // ISSUE37_FIND_RESUMES_AND_RETRIES_V1 (#37): the rate limit is a plain
    // value Compose does not observe, so a find paused by it waits here and
    // goes on when Reddit's window resets (before: it stopped for good); a
    // load the screen refused changes neither key, so it is tried again after
    // a pause (before: the bar said "Loading the rest" for good).
    var threadFindRateLimited by remember(post.id, state.postVisitId, sort.name) { mutableStateOf(false) }
    LaunchedEffect(threadFindNextNode?.id, threadFindLoadBusy) {
        val node = threadFindNextNode ?: return@LaunchedEffect
        if (threadFindLoadBusy) return@LaunchedEffect
        while (true) {
            while (RedditReadDiagnostics.rateLimitIsLow()) {
                threadFindRateLimited = true
                delay(THREAD_FIND_RATE_LIMIT_POLL_MS)
            }
            threadFindRateLimited = false
            threadFindAskedNodeId = node.id
            loadMore(node, false)
            // A started load changes threadFindLoadBusy and ends this effect.
            delay(THREAD_FIND_REFUSED_LOAD_RETRY_MS)
        }
    }
    val threadFindStillLoading = threadFindNextNode != null && (threadFindLoadBusy || !threadFindRateLimited)
    // ISSUE281_THREAD_READS_IN_THE_REPORT_V1: how much a find searched, once
    // its loading stops (counts only, never the query).
    val threadFindMatchesCurrent = threadFindMatchesQuery == threadFindRequest &&
        threadFindMatchesComments === viewportSortedComments
    LaunchedEffect(threadFindSearching, threadFindStillLoading, threadFindLoadBusy, threadFindMatchesCurrent) {
        if (
            !threadFindSearching ||
            threadFindStillLoading ||
            threadFindLoadBusy ||
            !threadFindMatchesCurrent ||
            threadFindReported
        ) {
            return@LaunchedEffect
        }
        threadFindReported = true
        // A find over a thread that was whole from the start is nothing to report.
        if (threadFindLoads == 0 && threadFindCoverage.unloadedNodes == 0) return@LaunchedEffect
        val stop = when {
            threadFindCoverage.unloadedNodes == 0 -> "complete"
            threadFindLoads >= THREAD_FIND_MAX_LOADS -> "cap"
            threadFindNextNode != null -> "rate_limit"
            else -> "failed"
        }
        val fields = arrayOf<Pair<String, Any?>>(
            "loaded" to threadFindCoverage.loadedComments,
            "total" to post.comments,
            "left" to threadFindCoverage.unloadedNodes,
            "loads" to threadFindLoads,
            "matches" to threadFindMatches.size,
            "stop" to stop,
        )
        withContext(Dispatchers.IO) { RedditReadDiagnostics.report(READ_EVENT_THREAD_FIND, *fields) }
    }
    val threadFindCoverageText = if (threadFindSearching && threadFindCoverage.unloadedNodes > 0) {
        threadFindCoverageLabel(
            loadedComments = threadFindCoverage.loadedComments,
            totalComments = post.comments,
            loading = threadFindStillLoading,
        ).asString()
    } else {
        null
    }
    val threadFindMatchBackground = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val threadFindActiveBackground = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
    // COMMENTAUDIT01_OP_ONLY_FIND_HIGHLIGHTS_ONLY_WHAT_IT_STEPS_TO_V1 (review 2026-11-23): with
    // the OP chip on, a comment by someone else held the text but was no match.
    val threadFindMatchIds = remember(threadFindMatches) { threadFindMatches.toHashSet() }
    val threadFindHighlight: (String) -> MarkdownHighlight? = { commentId ->
        threadFindAppliedQuery.takeIf { query ->
            threadFindOpen && query.isNotBlank() && (!threadFindOpOnly || commentId in threadFindMatchIds)
        }?.let { query ->
            MarkdownHighlight(
                query = query,
                background = if (commentId == threadFindActiveId) {
                    threadFindActiveBackground
                } else {
                    threadFindMatchBackground
                },
            )
        }
    }
    // REPLYCONTEXT01_REPLY_SCROLLS_THE_TARGET_ABOVE_THE_COMPOSER_V1: the composer
    // covers the bottom of the list, so the comment being answered is brought
    // fully into view above it (the keyboard moves the composer, so this
    // follows its settled position, twice at most).
    LaunchedEffect(replyTargetCommentId, post.id) {
        val targetId = replyTargetCommentId
        if (targetId == null) {
            composerTopInRootPx = -1
            return@LaunchedEffect
        }
        var settled = 0
        snapshotFlow { composerTopInRootPx }
            .filter { top -> top >= 0 }
            .distinctUntilChanged()
            .collectLatest {
                delay(250)
                if (settled >= 2) return@collectLatest
                settled += 1
                val rows = latestCommentRows
                val index = commentViewportLazyListIndex(
                    rows = rows,
                    rowKey = "comment:$targetId",
                    addCommentVisible = addCommentVisible,
                    liveStatusVisible = latestLiveStatusVisible,
                )
                if (index < 0) return@collectLatest
                var info = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { item -> item.key == "comment:$targetId" }
                if (info == null) {
                    listState.scrollToItem(index)
                    withFrameNanos { }
                    info = listState.layoutInfo.visibleItemsInfo
                        .firstOrNull { item -> item.key == "comment:$targetId" }
                }
                val target = info ?: return@collectLatest
                // AUDIT298C_REPLY_TARGET_NOT_UNDER_THE_HEADER_V1: the sort
                // header sticks over the top of the list; the comment being
                // answered is kept below it, not under it.
                val delta = replyTargetScrollDeltaPx(
                    itemTopPx = target.offset,
                    itemSizePx = target.size,
                    viewportStartPx = commentReadingTopPx(
                        viewportStartOffset = listState.layoutInfo.viewportStartOffset,
                        headerBottomPx = listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { item -> item.key == COMMENT_CONTROLS_ITEM_KEY }
                            ?.let { header -> header.offset + header.size },
                    ),
                    availableBottomPx = composerTopInRootPx - replyBoxTopInRootPx,
                    marginPx = replyTargetMarginPx,
                )
                if (delta != 0) listState.animateScrollBy(delta.toFloat())
            }
    }
    val topLevelCommentJumpVisible = state.topLevelCommentJumpButton &&
        !focusedBootstrapGate &&
        !activeCommentComposerVisible &&
        mainCommentRows.any { row -> row.comment.depth <= 0 }
    val commentsEntryReady = commentsEntryTargetReady(
        authenticated = authenticated,
        liveStateMatches = liveStateMatches,
        loading = redditCommentsState.loading,
        loadedCommentCount = sortedComments.size,
    )
    LaunchedEffect(
        post.id,
        state.postVisitId,
        focusedCommentId,
        commentControlsIndex,
        commentsEntryReady,
        sortedComments.size,
    ) {
        if (focusedCommentId != null || !commentsEntryReady) return@LaunchedEffect
        if (
            !state.isPostEntryTargetPending(
                state.postVisitId,
                FeedPostEntryTarget.COMMENTS,
            )
        ) {
            return@LaunchedEffect
        }
        snapshotFlow { listState.layoutInfo.totalItemsCount }
            .first { totalItems -> totalItems > commentControlsIndex }
        listState.scrollToItem(commentControlsIndex)
        state.consumePostEntryTarget(
            state.postVisitId,
            FeedPostEntryTarget.COMMENTS,
        )
    }

    LaunchedEffect(
        authenticated,
        liveStateMatches,
        redditCommentsState.fullDiscussionLoaded,
        redditCommentsState.fullDiscussionLoading,
        redditCommentsState.loadingMoreNodeId,
        redditCommentsState.failedMoreNodeId,
        redditCommentsState.contentRevision,
        mainCommentRows,
        liveStatusRowVisible,
        focusedBootstrapGate,
        focusedAnchorOwned,
        commentHydrationGestureGeneration,
        pendingHydrationCommit,
    ) {
        if (
            !authenticated ||
            !liveStateMatches ||
            !redditCommentsState.fullDiscussionLoaded ||
            focusedBootstrapGate
        ) {
            return@LaunchedEffect
        }
        // ISSUE298_MORE_LOADS_FROM_THE_END_THE_READER_COMES_FROM_V1: this run
        // knows the rows it started with; once a commit replaces them (the
        // held row's position lands in the next layout) it stands down until
        // the effect restarts with the new rows. Reading the old screen saw a
        // node that had just moved away and loaded it again.
        val rowsSource = viewportSortedComments
        snapshotFlow {
            if (viewportSortedComments !== rowsSource) return@snapshotFlow null
            val (firstVisible, lastVisible) = commentViewportVisibleRowLazyIndices(
                listState.layoutInfo.visibleItemsInfo.map { item ->
                    VisibleLazyCommentItem(item.index, item.key.toString(), item.offset, item.size)
                },
            )
            val hydrationAnchorPending = pendingHydrationCommit != null
            // UIPOST04_SEAMLESS_MORE_REPLIES_V1 (owner: loading is seamless,
            // never a tap): a node already on screen loads first, without the
            // per-gesture budget; the prefetch below the screen stays budgeted.
            commentViewportVisibleIdleMoreNode(
                rows = mainCommentRows,
                firstVisibleLazyIndex = firstVisible,
                lastVisibleLazyIndex = lastVisible,
                addCommentVisible = addCommentVisible,
                liveStatusVisible = liveStatusRowVisible,
                fullDiscussionLoaded = redditCommentsState.fullDiscussionLoaded,
                fullDiscussionLoading = redditCommentsState.fullDiscussionLoading,
                focusedAnchorOwned = focusedAnchorOwned,
                loadingMoreNodeId = redditCommentsState.loadingMoreNodeId,
                failedMoreNodeId = redditCommentsState.failedMoreNodeId,
                scrollInProgress = listState.isScrollInProgress,
                hydrationAnchorPending = hydrationAnchorPending,
                blockedMoreNodeIds = failedMoreNodeIds,
                focusedCommentId = focusedCommentId,
            )?.let { node -> node.id to true } ?: commentViewportAutoHydrationCandidate(
                rows = mainCommentRows,
                firstVisibleLazyIndex = firstVisible,
                lastVisibleLazyIndex = lastVisible,
                addCommentVisible = addCommentVisible,
                liveStatusVisible = liveStatusRowVisible,
                fullDiscussionLoaded = redditCommentsState.fullDiscussionLoaded,
                fullDiscussionLoading = redditCommentsState.fullDiscussionLoading,
                focusedAnchorOwned = focusedAnchorOwned,
                automaticHydrationBudget = commentHydrationBudget,
                loadingMoreNodeId = redditCommentsState.loadingMoreNodeId,
                failedMoreNodeId = redditCommentsState.failedMoreNodeId,
                scrollInProgress = listState.isScrollInProgress,
                hydrationAnchorPending = hydrationAnchorPending,
                blockedMoreNodeIds = failedMoreNodeIds,
            )?.let { node -> node.id to false }
        }.collect { candidate ->
            val (nodeId, onScreen) = candidate ?: return@collect
            val moreNode = mainCommentRows.firstOrNull { row -> row.comment.id == nodeId }
                ?.comment
                ?: return@collect
            if (onScreen) {
                uiDebugLog(
                    COMMENT_NAV_LOG_TAG,
                    "phase=hydration_visible_node post=${post.id} node=${moreNode.id} first=${listState.firstVisibleItemIndex} total=${listState.layoutInfo.totalItemsCount} rows=${mainCommentRows.size}",
                )
                loadMore(moreNode, false)
                return@collect
            }
            if (commentHydrationBudget <= 0) return@collect
            commentHydrationBudget -= 1
            uiDebugLog(
                COMMENT_NAV_LOG_TAG,
                "phase=hydration_budget_consume post=${post.id} generation=$commentHydrationGestureGeneration remaining=$commentHydrationBudget node=${moreNode.id}",
            )
            loadMore(moreNode, false)
        }
    }

    // M3223_ONE_ROUTE_TOP_BAR_V1: Back and the title stay reachable while the
    // thread scrolls (they were the list's first row and scrolled away).
    val routeTopBarScroll = rememberRouteTopBarScrollBehavior(
        canScroll = { listState.canScrollForward || listState.canScrollBackward },
    )
    Column(
        modifier = modifier.fillMaxSize(),
    ) {
        RouteTopBar(title = stringResource(R.string.feed_post), scrollBehavior = routeTopBarScroll, onBack = onBack)
        // POSTSTYLE_EDGE_TO_EDGE_V1 / COMMENTSTYLE_COMPACT_V1 (fork): either style takes the list's
        // side margin away; the rows that still want it put it back themselves.
        val compactComments = state.commentLayoutStyle == CommentLayoutStyle.COMPACT
        val edgeToEdgePost = state.postCardStyle == PostCardStyle.EDGE_TO_EDGE
        val fullWidthList = compactComments || edgeToEdgePost
        val listSideMargin = if (fullWidthList) ScreenMargin else 0.dp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coordinates ->
                    replyBoxTopInRootPx = coordinates.positionInRoot().y.toInt()
                },
        ) {
            RefreshableLazyColumn(
                state = listState,
                // ISSUE205_PASSIVE_SCROLL_POSITION_INDICATOR_V1
                scrollPositionIndicator = state.scrollPositionIndicator,
                scrollPositionMoreToLoad = commentThreadHasMoreToLoad(
                    rows = mainCommentRows,
                    loading = redditCommentsState.loading,
                ),
                // ISSUE273_ONLY_THE_THREAD_MOVES_THE_TOP_BAR_V1 (#273): the bar
                // hides with the thread's scroll only. On the whole screen it
                // also took a drag in the reply field over the thread (M3's
                // enterAlways takes it before the field can scroll), and the
                // screen moved behind the field.
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(routeTopBarScroll.nestedScrollConnection),
                userScrollEnabled = !focusedBootstrapGate,
                enabled = authenticated,
                isRefreshing = liveStateMatches && redditCommentsState.loading,
                onRefresh = if (authenticated) {
                    {
                        if (focusedCommentId != null) {
                            onRefreshRedditCommentsPreservingFocusedTarget(
                                accountStableId,
                                post.id,
                                sort,
                                focusedCommentId,
                            )
                        } else {
                            onRetryRedditComments(accountStableId, post.id, sort)
                        }
                    }
                } else {
                    null
                },
                contentPadding = PaddingValues(
                    start = if (fullWidthList) 0.dp else ScreenMargin,
                    top = 4.dp,
                    end = if (fullWidthList) 0.dp else ScreenMargin,
                    bottom = when {
                        !addCommentVisible -> 32.dp
                        activeCommentComposerVisible -> 224.dp
                        else -> 88.dp
                    },
                ),
            ) {
            // The row stays as an empty anchor: commentControlsIndex and the comment
            // viewport projection count it (Back and "Post" are in RouteTopBar).
            item("post-navigation") {}

                feedRowItem("post-card", fullWidthList && !edgeToEdgePost) {
                    PostCard(
                        post = post,
                        state = state,
                        onOpen = {},
                        onComments = {
                            postListScope.launch {
                                listState.animateScrollToItem(commentControlsIndex)
                            }
                        },
                        bodyMaxLines = Int.MAX_VALUE,
                        suppressWhenHiddenStateDiffers = false,
                        // ISSUE217_OPEN_POST_TAKES_SWIPE_ACTIONS_V1 (owner reversed the #16
                        // opt-out): the post card at the top swipes like a feed card;
                        // Hide works as the card's Hide/Unhide menu item (the card stays).
                        swipeActionsEnabled = true,
                        inPostDetail = true,
                        onEditPost = {
                            onResetPostEditState()
                            editingPost = true
                        },
                        onManagePost = {
                            onResetPostManageState()
                            managingAsModerator = false
                            managingPost = true
                        },
                        onModeratePost = {
                            onResetPostManageState()
                            managingAsModerator = true
                            managingPost = true
                        },
                        onDeletePost = {
                            onResetPostDeleteState()
                            deletingPost = true
                        },
                        onRefreshComments = if (authenticated) {
                            {
                                if (focusedCommentId != null) {
                                    onRefreshRedditCommentsPreservingFocusedTarget(
                                        accountStableId,
                                        post.id,
                                        sort,
                                        focusedCommentId,
                                    )
                                } else {
                                    onRetryRedditComments(accountStableId, post.id, sort)
                                }
                            }
                        } else {
                            null
                        },
                    )
                }
                if (state.localMutationsAllowed || state.activeAccountIsAuthenticated) {
                    item("add-comment") {
                        // Kept as a stable lazy-list index anchor for comment navigation/hydration.
                        // The actual composer launcher is bottom-anchored below the list.
                        Spacer(Modifier.height(1.dp))
                    }
                }

                stickyHeader("comment-controls") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        Column(Modifier.padding(horizontal = listSideMargin)) {
                            if (threadFindOpen) {
                                ThreadFindBar(
                                    query = threadFindQuery,
                                    onQueryChange = { query -> threadFindQuery = query },
                                    countLabel = if (!threadFindRequest.active) {
                                        null
                                    } else {
                                        threadFindCountLabel(
                                            active = threadFindActiveIndex,
                                            size = threadFindMatches.size,
                                        )
                                    },
                                    countDescription = threadFindCountDescription(
                                        active = threadFindActiveIndex,
                                        size = threadFindMatches.size,
                                    ).asString(),
                                    coverageLabel = threadFindCoverageText,
                                    onNext = { threadFindGoTo(true) },
                                    onPrevious = { threadFindGoTo(false) },
                                    onClose = closeThreadFind,
                                    onSearch = {
                                        if (threadFindQuery.isNotBlank()) {
                                            threadFindAppliedQuery = threadFindQuery
                                            threadFindPendingSearch =
                                                ThreadFindRequest(threadFindQuery, threadFindOpOnly)
                                        }
                                    },
                                    opOnly = threadFindOpOnly,
                                    // Turning it on goes to OP's first comment
                                    // once the matches are ready, as Search does.
                                    onOpOnlyChange = { opOnly ->
                                        threadFindOpOnly = opOnly
                                        threadFindActiveId = null
                                        if (opOnly) {
                                            threadFindPendingSearch =
                                                ThreadFindRequest(threadFindAppliedQuery, opOnly = true)
                                        }
                                    },
                                )
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        pluralStringResource(R.plurals.comments_count, post.comments, post.comments),
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (newIds.isNotEmpty()) {
                                        NewCommentBadge(pluralStringResource(R.plurals.post_new_comments, newIds.size, newIds.size))
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Box {
                                        TextButton(onClick = { sortMenu = true }) {
                                            // LOWUI7_LABELS_SAY_WHAT_A_CONTROL_DOES_V1 (OCB-240)
                                            val sortLabel = stringResource(sort.labelRes)
                                            val sortDescription = stringResource(R.string.post_sort_comments_description, sortLabel)
                                            Text(
                                                sortLabel,
                                                modifier = Modifier.semantics {
                                                    contentDescription = sortDescription
                                                },
                                            )
                                            Icon(
                                                Symbols.KeyboardArrowDown,
                                                contentDescription = null,
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = sortMenu,
                                            onDismissRequest = { sortMenu = false },
                                        ) {
                                            RedditCommentSort.entries.forEach { option ->
                                                // ISSUE219_COMMENT_SORT_MENU_MARKS_THE_CURRENT_SORT_V1:
                                                // as the community time-period menu.
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(option.labelRes)) },
                                                    modifier = Modifier.semantics { selected = option == sort },
                                                    trailingIcon = if (option == sort) {
                                                        { Icon(Symbols.Check, contentDescription = null) }
                                                    } else {
                                                        null
                                                    },
                                                    onClick = {
                                                        manualSortName = option.name
                                                        sortMenu = false
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    IconButton(onClick = openThreadFind) {
                                        Icon(
                                            Symbols.Search,
                                            contentDescription = stringResource(R.string.scr_find_in_thread),
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            )
                        }
                    }
                }
                if (liveStatusVisible && !pinnedCommentFailure) {
                    feedRowItem("live-comment-status", fullWidthList) {
                        LiveCommentStatus(
                            matches = liveStateMatches,
                            state = redditCommentsState,
                            onRetry = {
                                if (focusedCommentId != null) {
                                    onRefreshRedditCommentsPreservingFocusedTarget(
                                        accountStableId,
                                        post.id,
                                        sort,
                                        focusedCommentId,
                                    )
                                } else {
                                    onRetryRedditComments(accountStableId, post.id, sort)
                                }
                            },
                        )
                    }
                }
                items(
                    items = mainCommentRows,
                    key = CommentViewportRow::key,
                    contentType = CommentViewportRow::kind,
                ) { row ->
                    Column(Modifier.padding(horizontal = if (fullWidthList && !compactComments) ScreenMargin else 0.dp)) {
                    when (row.kind) {
                        CommentViewportRowKind.COMMENT -> {
                            // ISSUE16_COMMENT_SWIPE_ACTION_SURFACE_V1
                            val swipeComment = row.comment
                            val swipeCommentVote = state.effectiveCommentVote(swipeComment)
                            SwipeActionSurface(
                                modifier = Modifier.fillMaxWidth(),
                                // ISSUE285_THREAD_COLOURS_V1: the surface rounds every row's corners, which cut a
                                // notch out of a thread's card at each row; with the card the rows are square.
                                shape = if (compactComments || commentThreadChrome(state.effectiveCommentThreadColours).squareRows) {
                                    androidx.compose.ui.graphics.RectangleShape
                                } else {
                                    MaterialTheme.shapes.small
                                },
                                enabled = state.swipeActionsEnabled,
                                reduceMotion = state.motionReduced,
                                leftAction = commentSwipeActionVisual(
                                    action = state.commentSwipeLeftAction,
                                    vote = swipeCommentVote,
                                    enabled = commentSwipeActionEnabled(
                                        state,
                                        swipeComment,
                                        state.commentSwipeLeftAction,
                                    ),
                                    voteColorPalette = state.voteColorPalette,
                                    voteControlMode = state.voteControlMode,
                                    darkTheme = isDarkScheme(),
                                    accent = MaterialTheme.colorScheme.primary,
                                ),
                                rightAction = commentSwipeActionVisual(
                                    action = state.commentSwipeRightAction,
                                    vote = swipeCommentVote,
                                    enabled = commentSwipeActionEnabled(
                                        state,
                                        swipeComment,
                                        state.commentSwipeRightAction,
                                    ),
                                    voteColorPalette = state.voteColorPalette,
                                    voteControlMode = state.voteControlMode,
                                    darkTheme = isDarkScheme(),
                                    accent = MaterialTheme.colorScheme.primary,
                                ),
                                onLeft = {
                                    dispatchCommentSwipeAction(
                                        state,
                                        swipeComment,
                                        state.commentSwipeLeftAction,
                                    )
                                },
                                onRight = {
                                    dispatchCommentSwipeAction(
                                        state,
                                        swipeComment,
                                        state.commentSwipeRightAction,
                                    )
                                },
                            ) { swipeContentModifier ->
                                Box(
                                    modifier = swipeContentModifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.background),
                                ) {
                                    CommentRow(
                            post = post,
                            comment = row.comment,
                            state = state,
                            focusedCommentId = focusedCommentId,
                            replyTargetCommentId = replyTargetCommentId,
                            focusedLandingActive = focusedAnchorOwned,
                            focusedArrivalPulseGeneration = focusedArrivalPulseGeneration,
                            focusedArrivalPulsePlayed = focusedArrivalPulsePlayed,
                            onFocusedArrivalPulsePlayed = { generation ->
                                focusedArrivalPulsePlayed = generation
                            },
                            newCommentIds = newIds,
                            collapsed = row.comment.id in collapsedCommentIds,
                            threadVisual = branchRailVisualByCommentId[row.comment.id],
                            parentConnectorVisual =
                                parentConnectorVisualByCommentId[row.comment.id],
                            onToggleComment = toggleComment,
                            findHighlight = threadFindHighlight(row.comment.id),
                            onReply = { comment -> openComposer(comment) },
                            onDelete = { comment ->
                                onResetCommentDeleteState()
                                deletingCommentId = comment.id
                            },
                            onEdit = { comment ->
                                onResetCommentEditState()
                                if (
                                    commentContainsUnsupportedEditableInlineMedia(
                                        body = comment.body,
                                        hasLocalMedia = comment.localMediaUri != null,
                                    )
                                ) {
                                    inlineMediaEditBlocked = true
                                    editingCommentId = null
                                } else {
                                    inlineMediaEditBlocked = false
                                    editingCommentId = comment.id
                                }
                            },
                                                        )
                                }
                            }
                        }
                        CommentViewportRowKind.MORE_REPLIES -> MoreRepliesRow(
                            comment = row.comment,
                            loading = redditCommentsState.loadingMoreNodeId == row.comment.id ||
                                pendingHydrationCommit?.moreNodeId == row.comment.id,
                            failed = redditCommentsState.failedMoreNodeId == row.comment.id ||
                                row.comment.id in failedMoreNodeIds,
                            // BLOCKPAGE02_SMALLER_READ_SURFACES_NAME_THE_BLOCK_PAGE_V1: the
                            // last failed node's details are the comment state's.
                            failureDetails = redditCommentsState.failureDetails
                                .takeIf { redditCommentsState.failedMoreNodeId == row.comment.id },
                            fullDiscussionReady = redditCommentsState.fullDiscussionLoaded,
                            fullDiscussionLoading = redditCommentsState.fullDiscussionLoading,
                            onRetry = { comment -> loadMore(comment, true) },
                            loadingFence = pendingHydrationCommit?.takeIf { fence -> fence.moreNodeId == row.comment.id },
                        )
                    }
                    val showDivider = when (row.kind) {
                        CommentViewportRowKind.COMMENT -> true
                        CommentViewportRowKind.MORE_REPLIES -> commentTransportMoreRowVisible(
                            fullDiscussionReady = redditCommentsState.fullDiscussionLoaded,
                            fullDiscussionLoading = redditCommentsState.fullDiscussionLoading,
                            loading = redditCommentsState.loadingMoreNodeId == row.comment.id ||
                                pendingHydrationCommit?.moreNodeId == row.comment.id,
                            failed = redditCommentsState.failedMoreNodeId == row.comment.id ||
                                row.comment.id in failedMoreNodeIds,
                        )
                    }
                    if (showDivider) {
                        if (compactComments) {
                            // COMMENTSTYLE_COMPACT_V1: a line only where a thread ends.
                            if (row.kind == CommentViewportRowKind.COMMENT &&
                                branchRailVisualByCommentId[row.comment.id]?.endsThread != false
                            ) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                )
                            }
                        } else if (commentThreadChrome(state.effectiveCommentThreadColours).rowDividers) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 12.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f),
                            )
                        } else if (row.kind == CommentViewportRowKind.COMMENT &&
                            branchRailVisualByCommentId[row.comment.id]?.endsThread != false
                        ) {
                            // ISSUE285_THREAD_COLOURS_V1: no strokes inside a thread's card; a gap between cards.
                            Spacer(Modifier.height(THREAD_CARD_GAP_DP.dp))
                        }
                    }
                    }
                }
                if (focusedAnchorOwned) {
                    item(FOCUSED_COMMENT_LANDING_SPACE_KEY) {
                        Spacer(Modifier.fillParentMaxHeight(0.60f))
                    }
                } else if (focusedLandingSpaceKeptPx > 0) {
                    // AUDIT298C_LANDING_SPACE_SHRINKS_OUT_OF_SIGHT_V1: once the
                    // reader scrolls, the space keeps the part on screen and
                    // gives up only what has gone below the screen.
                    item(FOCUSED_COMMENT_LANDING_SPACE_KEY) {
                        Spacer(Modifier.height(with(LocalDensity.current) { focusedLandingSpaceKeptPx.toDp() }))
                    }
                }
            }

            if (addCommentVisible && !focusedBootstrapGate) {
                // COMPOSER232_COMPOSER_SITS_ON_THE_KEYBOARD_V1 (#232): the composer
                // fits above the keyboard by the IME ruler, as CommentEditScreen
                // does; imePadding counted the navigation bar the route already
                // leaves out and left a see-through strip above the keyboard.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .fitInside(WindowInsetsRulers.Ime.current),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                if (activeCommentComposerVisible) {
                    CommentComposerScreen(
                        post = post,
                        state = state,
                        commentSort = sort,
                        commentWriteState = commentWriteState,
                        onSubmitComment = onSubmitComment,
                        onAuthorizeCommentWrite = onAuthorizeCommentWrite,
                        onCancelCommentWriteAuthorization = onCancelCommentWriteAuthorization,
                        onResetCommentWriteState = onResetCommentWriteState,
                        commentMediaPolicies = commentMediaPolicies,
                        onLoadCommentMediaPolicy = onLoadCommentMediaPolicy,
                        threadComments = sessionComments,
                        mentionSearchState = mentionSearchState,
                        onSearchMentions = onSearchMentions,
                        onClose = state::closeCommentComposer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coordinates ->
                                composerTopInRootPx = coordinates.positionInRoot().y.toInt()
                            },
                    )
                } else {
                    CommentComposerLauncher(
                        onClick = { openComposer(null) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                }
            }

            if (topLevelCommentJumpVisible) {
                TopLevelCommentJumpButton(
                    onNext = { jumpToTopLevelComment(TopLevelCommentJumpDirection.NEXT) },
                    onPrevious = { jumpToTopLevelComment(TopLevelCommentJumpDirection.PREVIOUS) },
                    modifier = Modifier
                        .align(
                            if (state.interactionSide.floatingActionAtStart()) {
                                Alignment.BottomStart
                            } else {
                                Alignment.BottomEnd
                            },
                        )
                        .padding(
                            horizontal = 16.dp,
                            vertical = if (addCommentVisible) 80.dp else 16.dp,
                        ),
                )
            }

            if (focusedBootstrapGate) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    // LOWUX4_COMMENT_LINK_GATE_KEEPS_A_WAY_OUT_V1 (OCB-241): the gate
                    // covered the screen's Back for as long as the landing took; it
                    // keeps Back, and "Show thread" hands the scroll to the reader.
                    Box(modifier = Modifier.fillMaxSize()) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
                        ) {
                            Icon(Symbols.ArrowBack, contentDescription = stringResource(R.string.feed_back))
                        }
                        if (focusedOpeningIndicatorVisible) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                InlineProgressIndicator()
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = stringResource(R.string.feed_opening_comment),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(
                                    onClick = { releaseFocusedAnchorForReaderNavigation("show_thread") },
                                    modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.feed_show_thread))
                                }
                            }
                        }
                    }
                }
            }
            }
    }
}

@Composable
private fun PostDeleteConfirmButton(deleteState: PostDeleteUiState, onDelete: () -> Unit) {
    TextButton(
        enabled = deleteState.phase != PostDeletePhase.FAILED || deleteState.retryable,
        onClick = onDelete,
    ) {
        Text(
            if (deleteState.phase == PostDeletePhase.FAILED && deleteState.retryable) stringResource(R.string.error_write_retry) else stringResource(R.string.all_delete),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun postDeleteDialogMessage(state: PostDeleteUiState): String = when (state.phase) {
    PostDeletePhase.AUTHORIZATION_REQUIRED ->
        stringResource(R.string.scr_post_delete_1)
    PostDeletePhase.FAILED -> when (state.failureKind) {
        PostDeleteFailureKind.CONFIGURATION -> stringResource(R.string.scr_post_delete_2)
        PostDeleteFailureKind.ACCOUNT_CHANGED -> stringResource(R.string.scr_post_delete_3)
        PostDeleteFailureKind.NOT_OWNER -> stringResource(R.string.scr_post_delete_4)
        PostDeleteFailureKind.BROWSER_LAUNCH -> stringResource(R.string.scr_post_delete_5)
        PostDeleteFailureKind.CALLBACK -> stringResource(R.string.scr_post_delete_6)
        PostDeleteFailureKind.AUTHORIZATION -> stringResource(R.string.scr_post_delete_7)
        PostDeleteFailureKind.SESSION -> stringResource(R.string.scr_post_delete_8)
        PostDeleteFailureKind.RATE_LIMIT -> state.retryAfterMs?.let { retryAfterMs ->
            stringResource(R.string.scr_post_delete_rate_limited_seconds, (retryAfterMs / 1000L).coerceAtLeast(1L))
        } ?: stringResource(R.string.scr_post_delete_10)
        PostDeleteFailureKind.HTTP -> state.httpStatusCode?.let { statusCode ->
            stringResource(R.string.scr_post_delete_http, statusCode)
        } ?: stringResource(R.string.scr_post_delete_12)
        PostDeleteFailureKind.TRANSPORT -> stringResource(R.string.scr_post_delete_13)
        PostDeleteFailureKind.PROTOCOL -> stringResource(R.string.scr_post_delete_14)
        PostDeleteFailureKind.ALREADY_DELETING -> stringResource(R.string.scr_post_delete_15)
        PostDeleteFailureKind.OUTCOME_UNKNOWN -> stringResource(R.string.scr_post_delete_16)
        PostDeleteFailureKind.NOT_DELETED -> stringResource(R.string.scr_post_delete_17)
        null -> stringResource(R.string.scr_post_delete_18)
    }
    else -> stringResource(R.string.scr_post_delete_19)
}

@Composable
private fun LiveCommentStatus(
    matches: Boolean,
    state: RedditCommentsUiState,
    onRetry: () -> Unit,
) {
    val loading = !matches || state.loading || state.fullDiscussionLoading
    val hasCachedComments = matches && state.comments.isNotEmpty()
    val failure = state.failureKind
    if (!loading && failure != null) {
        ErrorNotice(
            presentation = redditCommentsErrorPresentation(
                failureKind = failure,
                details = state.failureDetails,
                retryable = state.failureRetryable,
                showingCachedContent = hasCachedComments,
            ),
            diagnosticScopeKey = "comments_thread",
            modifier = Modifier.padding(top = 10.dp),
            onAction = { action ->
                if (action == ErrorActionKind.RETRY) onRetry()
            },
        )
        return
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                InlineProgressIndicator()
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = when {
                    state.fullDiscussionLoading && !state.fullDiscussionLoaded && hasCachedComments ->
                        stringResource(R.string.all_loading_full_discussion)
                    loading && hasCachedComments ->
                        stringResource(R.string.all_showing_cached_comments_refreshing)
                    loading -> stringResource(R.string.all_loading_comments)

                    else -> stringResource(R.string.all_no_comments_returned)
                },
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun commentDeleteDialogMessage(state: CommentDeleteUiState): String = when (state.phase) {
    CommentDeletePhase.IDLE ->
        stringResource(R.string.scr_comment_delete_1)
    CommentDeletePhase.AUTHORIZATION_REQUIRED ->
        stringResource(R.string.scr_comment_delete_2)
    CommentDeletePhase.AUTHORIZING ->
        stringResource(R.string.scr_comment_delete_3)
    CommentDeletePhase.AWAITING_CALLBACK ->
        stringResource(R.string.scr_comment_delete_4)
    CommentDeletePhase.SENDING ->
        stringResource(R.string.scr_comment_delete_5)
    CommentDeletePhase.SUCCEEDED ->
        stringResource(R.string.scr_comment_delete_6)
    CommentDeletePhase.FAILED -> when (state.failureKind) {
        CommentDeleteFailureKind.CONFIGURATION ->
            stringResource(R.string.scr_comment_delete_7)
        CommentDeleteFailureKind.ACCOUNT_CHANGED ->
            stringResource(R.string.scr_comment_delete_8)
        CommentDeleteFailureKind.NOT_OWNER ->
            stringResource(R.string.scr_comment_delete_9)
        CommentDeleteFailureKind.BROWSER_LAUNCH ->
            stringResource(R.string.scr_comment_delete_10)
        CommentDeleteFailureKind.CALLBACK ->
            stringResource(R.string.scr_comment_delete_11)
        CommentDeleteFailureKind.AUTHORIZATION ->
            stringResource(R.string.scr_comment_delete_12)
        CommentDeleteFailureKind.SESSION ->
            stringResource(R.string.scr_comment_delete_13)
        CommentDeleteFailureKind.RATE_LIMIT ->
            stringResource(R.string.scr_comment_delete_14)
        CommentDeleteFailureKind.HTTP ->
            state.httpStatusCode?.let { code ->
                stringResource(R.string.scr_comment_delete_http, code)
            } ?: stringResource(R.string.scr_comment_delete_16)
        CommentDeleteFailureKind.TRANSPORT ->
            stringResource(R.string.scr_comment_delete_17)
        CommentDeleteFailureKind.PROTOCOL ->
            stringResource(R.string.scr_comment_delete_18)
        CommentDeleteFailureKind.OUTCOME_NOT_CONFIRMED ->
            // LOWUI_DELETE_NOT_CONFIRMED_SAYS_MAY_V1 (OCB-172)
            stringResource(R.string.scr_comment_delete_19)
        CommentDeleteFailureKind.ALREADY_DELETING ->
            stringResource(R.string.scr_comment_delete_20)
        null ->
            stringResource(R.string.scr_comment_delete_21)
    }
}

internal fun commentAuthorProfileTarget(author: String): String? {
    val normalized = author.trim()
    return normalized.takeIf {
        it.isNotEmpty() && !it.equals("[deleted]", ignoreCase = true)
    }
}

@Composable
private fun CommentRow(
    post: Post,
    comment: Comment,
    state: SubshellState,
    focusedCommentId: String?,
    focusedLandingActive: Boolean,
    focusedArrivalPulseGeneration: Int,
    newCommentIds: Set<String>,
    threadVisual: CommentBranchRailVisual?,
    focusedArrivalPulsePlayed: Int = 0,
    onFocusedArrivalPulsePlayed: (Int) -> Unit = {},
    parentConnectorVisual: CommentParentConnectorVisual?,
    onToggleComment: (String) -> Unit,
    onReply: (Comment) -> Unit,
    onEdit: (Comment) -> Unit,
    onDelete: (Comment) -> Unit,
    findHighlight: MarkdownHighlight? = null,
    collapsed: Boolean = comment.id in state.collapsedCommentIds,
    replyTargetCommentId: String? = null,
) {
    val focused = comment.id == focusedCommentId
    // COMMENTSTYLE_COMPACT_V1 (fork): tight rows, straight depth lines, no card, and the action
    // row only after a tap on the comment.
    val compact = state.commentLayoutStyle == CommentLayoutStyle.COMPACT
    var compactActionsShown by rememberSaveable(comment.id) { mutableStateOf(false) }
    val compactLevel = comment.depth.coerceIn(0, COMPACT_COMMENT_MAX_LEVELS)
    val replyTarget = comment.id == replyTargetCommentId
    val isNew = comment.id in newCommentIds
    val newReplies = newDescendantCount(comment, newCommentIds)
    val focusedPulse = remember(comment.id) { Animatable(0f) }
    val vote = state.effectiveCommentVote(comment)
    val displayedUpvotes = state.effectiveCommentScore(comment)
    val displayedTime = commentTimeLabel(
        relativeAge = shortAge(comment.age),
        createdEpochSeconds = comment.createdEpochSeconds,
        format = state.commentTimeFormat,
    )
    val accent = Color(comment.accent)
    val context = LocalContext.current
    val notices = LocalViewportErrorHostState.current
    val ownActions = ownContentActions(
        activeUsername = state.activeAccountUsername,
        author = comment.author,
        contentType = OwnContentType.COMMENT,
    )
    // EDITCOMMENT01_EDIT_ONLY_A_REDDIT_COMMENT_V1: the editor needs a Reddit
    // comment ID (CommentEditScreen draws nothing without one), so a comment
    // without one (a local "local-comment-…" row) offers no Edit.
    val hasRedditCommentId = remember(comment.id) {
        runCatching { normalizeCommentEditFullname(comment.id) }.isSuccess
    }
    val authorProfileTarget = commentAuthorProfileTarget(comment.author)
    var deletedAuthorUnavailableVisible by rememberSaveable(comment.id) {
        mutableStateOf(false)
    }
    var reportDialogVisible by rememberSaveable(comment.id) {
        mutableStateOf(false)
    }
    var copySheetVisible by rememberSaveable(comment.id) {
        mutableStateOf(false)
    }
    val onAuthorClick = {
        if (authorProfileTarget == null) {
            if (comment.author.equals("[deleted]", ignoreCase = true)) {
                deletedAuthorUnavailableVisible = true
            }
        } else {
            deletedAuthorUnavailableVisible = false
            state.openUser(
                authorProfileTarget,
                ProfileActivityEvidence.COMMENT,
            )
        }
    }

    LaunchedEffect(collapsed) {
        if (collapsed) deletedAuthorUnavailableVisible = false
    }

    LaunchedEffect(focused, comment.id, comment.author, comment.body) {
        if (focused) {
            uiDebugLog(
                COMMENT_NAV_LOG_TAG,
                "phase=focused_row_composed target=${comment.id} author=${comment.author} bodyLength=${comment.body.length}",
            )
        }
    }

    // AUDIT298C_RECREATION_DOES_NOT_LAND_AGAIN_V1: each arrival pulses once;
    // the row coming back on screen or a recreated activity does not replay it.
    LaunchedEffect(focused, focusedArrivalPulseGeneration) {
        if (focused && focusedArrivalPulseShouldPlay(focusedArrivalPulseGeneration, focusedArrivalPulsePlayed)) {
            onFocusedArrivalPulsePlayed(focusedArrivalPulseGeneration)
            focusedPulse.snapTo(FOCUSED_COMMENT_PULSE_START_ALPHA)
            focusedPulse.animateTo(
                targetValue = 0f,
                animationSpec = tween(FOCUSED_COMMENT_PULSE_DURATION_MS),
            )
        } else if (!focused) {
            focusedPulse.snapTo(0f)
        }
    }

    val focusedPulseColor = MaterialTheme.colorScheme.primary
    // ISSUE226_REMOVED_COMMENT_STANDS_OUT_V1 (owner, from a phone screenshot:
    // the pale badge was easy to miss): a removed comment has a red edge.
    val removedEdgeColor = MaterialTheme.colorScheme.error
    // ISSUE218_COMMENT_RAILS_KEEP_THEIR_CONTRAST_V1: rail colours come from the
    // stored per-comment accent (cache codec, unchanged); what is drawn reaches
    // 3:1 for the emphasised rails and 1.5:1 for the faintest ancestors, so
    // the fade still shows depth (light theme was 1.3–1.5:1).
    val railBackground = MaterialTheme.colorScheme.surface
    fun railColor(accent: Color, alpha: Float): Color =
        accent.copy(alpha = alpha).withMinContrast(
            railBackground,
            1.5f + 1.5f * ((alpha - 0.18f) / 0.44f).coerceIn(0f, 1f),
        )
    // ISSUE285_THREAD_COLOURS_V1: coloured lines (warm to cold by lane, or one accent colour) and a card
    // for each top-level comment's thread; off is the look comments always had.
    val threadColours = state.effectiveCommentThreadColours
    val threadAccent = MaterialTheme.colorScheme.primary
    val threadCardColor = MaterialTheme.colorScheme.surfaceContainerHigh
    fun threadLaneColor(index: Int): Color {
        val base = if (threadColours == CommentThreadColours.BY_DEPTH) {
            THREAD_DEPTH_COLOURS[index.coerceIn(0, THREAD_DEPTH_COLOURS.lastIndex)]
        } else {
            threadAccent
        }
        return base.withMinContrast(threadCardColor, 3f)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (focusedLandingActive) {
                    Modifier
                } else {
                    Modifier.animateContentSize()
                },
            )
            .drawBehind {
                if (compact) {
                    // One straight line per level, the whole height of the row, so a line runs
                    // unbroken from a parent down through all of its replies.
                    for (level in 1..compactLevel) {
                        val x = (COMPACT_COMMENT_LINE_BASE_DP + (level - 1) * COMPACT_COMMENT_INDENT_DP).dp.toPx()
                        drawLine(
                            color = THREAD_DEPTH_COLOURS[(level - 1) % THREAD_DEPTH_COLOURS.size]
                                .withMinContrast(railBackground, 2f),
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                    }
                    return@drawBehind
                }
                if (threadColours != CommentThreadColours.OFF) {
                    val inset = THREAD_CARD_INSET_DP.dp.toPx()
                    val radius = THREAD_CARD_RADIUS_DP.dp.toPx()
                    val startsThread = (threadVisual?.actualDepth ?: comment.depth) == 0
                    val endsThread = threadVisual?.endsThread ?: true
                    val cardPath = androidx.compose.ui.graphics.Path().apply {
                        addRoundRect(
                            androidx.compose.ui.geometry.RoundRect(
                                left = inset,
                                top = 0f,
                                right = size.width - inset,
                                bottom = size.height,
                                topLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(if (startsThread) radius else 0f),
                                topRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(if (startsThread) radius else 0f),
                                bottomLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(if (endsThread) radius else 0f),
                                bottomRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(if (endsThread) radius else 0f),
                            ),
                        )
                    }
                    drawPath(cardPath, threadCardColor)
                    if (startsThread) {
                        clipPath(cardPath) {
                            drawRect(
                                color = threadLaneColor(0),
                                topLeft = Offset(inset, 0f),
                                size = androidx.compose.ui.geometry.Size(size.width - 2 * inset, THREAD_CARD_EDGE_DP.dp.toPx()),
                            )
                        }
                    }
                }
                val threadShift = if (threadColours == CommentThreadColours.OFF) 0f else THREAD_RAIL_SHIFT_DP.dp.toPx()
                when (state.commentHierarchyStyle) {
                    CommentHierarchyStyle.GUIDE_LINES -> {
                        val railVisual = threadVisual
                        val railAccents = railVisual?.railAccents.orEmpty()
                        val railIds = railVisual?.railIds.orEmpty()
                        val railCount = railAccents.size
                        val layoutRailCount = railVisual?.layoutRailCount ?: railCount
                        // REPLYCONTEXT03_RAIL_STARTS_IN_THE_PARENT_V1: the lines the next
                        // row (a direct reply) starts leave this comment from its middle.
                        val railFromParent = state.commentRailFromParent
                        railVisual?.startsInNextRowRailIndices.orEmpty()
                            .takeIf { railFromParent }.orEmpty().forEach { nextIndex ->
                            val x = commentBranchRailPositionDp(
                                branchRailIndex = nextIndex,
                                branchRailCount = layoutRailCount,
                            ).dp.toPx() + threadShift
                            drawLine(
                                color = if (threadColours == CommentThreadColours.OFF) {
                                    railColor(accent, 0.45f)
                                } else {
                                    threadLaneColor(nextIndex)
                                },
                                start = Offset(x, size.height / 2f),
                                end = Offset(x, size.height),
                                strokeWidth = if (threadColours == CommentThreadColours.OFF) 1.5.dp.toPx() else THREAD_LINE_DP.dp.toPx(),
                            )
                        }
                        if (railVisual != null && railCount > 0 && layoutRailCount >= railCount) {
                            val connectorY = 22.dp.toPx().coerceAtMost(size.height)
                            val isolatedStubHalfHeight = 4.dp.toPx()
                            railAccents.forEachIndexed { index, railAccent ->
                                val railId = railIds.getOrNull(index) ?: return@forEachIndexed
                                val x = commentBranchRailPositionDp(
                                    branchRailIndex = index,
                                    branchRailCount = layoutRailCount,
                                ).dp.toPx() + threadShift
                                val continuesFromPrevious =
                                    railId in railVisual.continuesFromPreviousRailIds
                                val continuesToNext = railId in railVisual.continuesToNextRailIds
                                // REPLYCONTEXT03_RAIL_STARTS_IN_THE_PARENT_V1: the parent drew the start.
                                var lineStartY = if (
                                    continuesFromPrevious ||
                                        (railFromParent && railId in railVisual.startedByPreviousRowRailIds)
                                ) {
                                    0f
                                } else {
                                    connectorY
                                }
                                var lineEndY = if (continuesToNext) size.height else connectorY
                                if (lineStartY == lineEndY) {
                                    lineStartY = (connectorY - isolatedStubHalfHeight).coerceAtLeast(0f)
                                    lineEndY = (connectorY + isolatedStubHalfHeight).coerceAtMost(size.height)
                                }
                                val relativePosition = if (layoutRailCount <= 1) {
                                    1f
                                } else {
                                    index.toFloat() / (layoutRailCount - 1).toFloat()
                                }
                                drawLine(
                                    color = if (threadColours == CommentThreadColours.OFF) {
                                        railColor(Color(railAccent), 0.18f + (0.50f * relativePosition))
                                    } else {
                                        threadLaneColor(index)
                                    },
                                    start = Offset(x, lineStartY),
                                    end = Offset(x, lineEndY),
                                    strokeWidth = if (threadColours == CommentThreadColours.OFF) 1.5.dp.toPx() else THREAD_LINE_DP.dp.toPx(),
                                )
                            }

                            val lastRailX = commentBranchRailPositionDp(
                                branchRailIndex = railCount - 1,
                                branchRailCount = layoutRailCount,
                            ).dp.toPx() + threadShift
                            val connectorColor = if (threadColours == CommentThreadColours.OFF) {
                                railColor(accent, 0.62f)
                            } else {
                                threadLaneColor(railCount - 1)
                            }
                            val connectorWidth = if (threadColours == CommentThreadColours.OFF) 1.5.dp.toPx() else THREAD_LINE_DP.dp.toPx()
                            if (railVisual.startsNewBranchLane) {
                                val previousRailX = if (railCount > 1) {
                                    commentBranchRailPositionDp(
                                        branchRailIndex = railCount - 2,
                                        branchRailCount = layoutRailCount,
                                    ).dp.toPx() + threadShift
                                } else if (threadColours == CommentThreadColours.OFF) {
                                    0f
                                } else {
                                    // inside the card, not out in its margin
                                    THREAD_CARD_INSET_DP.dp.toPx()
                                }
                                drawLine(
                                    color = connectorColor,
                                    start = Offset(previousRailX, connectorY),
                                    end = Offset(lastRailX, connectorY),
                                    strokeWidth = connectorWidth,
                                )
                            }
                            val gutterEndX = commentBranchRailGutterDp(
                                branchRailCount = railCount,
                                layoutRailCount = layoutRailCount,
                            ).dp.toPx()
                            drawLine(
                                color = connectorColor,
                                start = Offset(lastRailX, connectorY),
                                end = Offset(gutterEndX, connectorY),
                                strokeWidth = connectorWidth,
                            )
                        }
                    }
                    CommentHierarchyStyle.PARENT_CONNECTORS -> {
                        val visual = parentConnectorVisual
                        if (visual != null) {
                            /*
                             * ISSUE10A3_PARENT_EDGE_GEOMETRY_V1
                             *
                             * Incoming edges enter a child close to its header.
                             * Outgoing edges do NOT originate beside the
                             * parent's username. They leave near the lower edge
                             * of the complete parent comment.
                             */
                            val childEntryY =
                                22.dp.toPx().coerceAtMost(size.height)
                            val parentExitY =
                                (size.height - 18.dp.toPx())
                                    .coerceIn(0f, size.height)
                            val strokeWidth = 1.5.dp.toPx()

                            visual.ancestorContinuationLanes.forEach { lane ->
                                val x = commentParentConnectorPositionDp(
                                    lane.connectorDepth,
                                ).dp.toPx()

                                drawLine(
                                    color = railColor(Color(lane.accent), 0.34f),
                                    start = Offset(x, 0f),
                                    end = Offset(x, size.height),
                                    strokeWidth = strokeWidth,
                                )
                            }

                            /*
                             * Child side of parent -> child.
                             *
                             * For a final sibling the parent's lane terminates
                             * at the child header. When another direct sibling
                             * follows, the lane remains alive through this
                             * subtree.
                             */
                            visual.incomingLane?.let { lane ->
                                val x = commentParentConnectorPositionDp(
                                    lane.connectorDepth,
                                ).dp.toPx()

                                val lineEndY =
                                    if (visual.incomingContinuesToNextSibling) {
                                        size.height
                                    } else {
                                        childEntryY
                                    }

                                drawLine(
                                    color = railColor(Color(lane.accent), 0.62f),
                                    start = Offset(x, 0f),
                                    end = Offset(x, lineEndY),
                                    strokeWidth = strokeWidth,
                                )

                                val gutterEndX =
                                    commentParentConnectorGutterDp(
                                        visual.structuralDepth,
                                    ).dp.toPx()

                                drawLine(
                                    color = railColor(Color(lane.accent), 0.62f),
                                    start = Offset(x, childEntryY),
                                    end = Offset(gutterEndX, childEntryY),
                                    strokeWidth = strokeWidth,
                                )
                            }

                            /*
                             * Parent side of parent -> child.
                             *
                             * This is the visual change requested by ISSUE10:
                             * the edge attaches to the parent near its lower
                             * boundary, not across the username/header.
                             */
                            visual.outgoingLane?.let { lane ->
                                val x = commentParentConnectorPositionDp(
                                    lane.connectorDepth,
                                ).dp.toPx()

                                val childGutterEndX =
                                    commentParentConnectorGutterDp(
                                        visual.structuralDepth + 1,
                                    ).dp.toPx()

                                drawLine(
                                    color = railColor(Color(lane.accent), 0.62f),
                                    start = Offset(x, parentExitY),
                                    end = Offset(childGutterEndX, parentExitY),
                                    strokeWidth = strokeWidth,
                                )

                                drawLine(
                                    color = railColor(Color(lane.accent), 0.62f),
                                    start = Offset(x, parentExitY),
                                    end = Offset(x, size.height),
                                    strokeWidth = strokeWidth,
                                )
                            }
                        }
                    }
                }
            }
            .then(
                if (compact) {
                    Modifier.padding(
                        start = (COMPACT_COMMENT_LINE_BASE_DP + compactLevel * COMPACT_COMMENT_INDENT_DP + 6).dp,
                        top = 4.dp,
                        end = 8.dp,
                        bottom = 3.dp,
                    )
                } else {
                    Modifier
                },
            )
            .padding(
                start = if (compact) 0.dp else when (state.commentHierarchyStyle) {
                    CommentHierarchyStyle.GUIDE_LINES -> {
                        val gutter = threadVisual?.let { visual ->
                            commentBranchRailGutterDp(
                                branchRailCount = visual.branchRailCount,
                                layoutRailCount = visual.layoutRailCount,
                            )
                        }?.dp?.let { rails ->
                            if (threadColours != CommentThreadColours.OFF) rails + THREAD_RAIL_SHIFT_DP.dp else rails
                        } ?: 0.dp
                        // REPLYCONTEXT02_REPLIES_INDENT_WITH_DEPTH_V1
                        gutter + commentDepthIndentDp(comment.depth, state.commentIndentSize.stepDp).dp
                    }
                    CommentHierarchyStyle.PARENT_CONNECTORS ->
                        parentConnectorVisual?.gutterDp?.dp ?: 0.dp
                },
            )
            .then(
                if (compact) {
                    Modifier
                } else {
                    Modifier.padding(start = 12.dp, top = 10.dp, end = 2.dp, bottom = 6.dp)
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    if (comment.removedByModerator) {
                        val edgeWidth = 3.dp.toPx()
                        drawRoundRect(
                            color = removedEdgeColor,
                            topLeft = Offset(-8.dp.toPx(), 0f),
                            size = Size(edgeWidth, size.height),
                            cornerRadius = CornerRadius(edgeWidth / 2f, edgeWidth / 2f),
                        )
                    }
                    if (focused || replyTarget) {
                        val radius = 10.dp.toPx()
                        drawRoundRect(
                            color = focusedPulseColor.copy(
                                alpha = FOCUSED_COMMENT_PERSISTENT_SHADE_ALPHA + focusedPulse.value,
                            ),
                            cornerRadius = CornerRadius(radius, radius),
                        )
                        drawRoundRect(
                            color = focusedPulseColor.copy(
                                alpha = FOCUSED_COMMENT_PERSISTENT_OUTLINE_ALPHA +
                                    focusedPulse.value.coerceAtMost(0.16f),
                            ),
                            cornerRadius = CornerRadius(radius, radius),
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                    }
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .then(
                        if (compact || state.commentCollapseMode.collapsesFromHeader) {
                            Modifier.clickable { onToggleComment(comment.id) }
                        } else {
                            Modifier
                        },
                    )
                    .padding(vertical = if (compact) 0.dp else 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // ISSUE22_COMMENT_AUTHOR_AVATARS_SETTING_V1
                CommentAuthorAvatar(
                    author = comment.author,
                    accent = accent,
                    avatarUri = commentRowAvatarUri(state, comment.author),
                    // LOWUI7_TOUCH_TARGETS_ARE_48DP_V1 (OCB-243): the avatar is an
                    // extra touch area for the author; screen readers get one
                    // target, the name beside it.
                    modifier = Modifier
                        .clearAndSetSemantics {}
                        .size(if (compact) 20.dp else 25.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onAuthorClick),
                )
                Spacer(Modifier.width(7.dp))
                Box(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .clickable(onClick = onAuthorClick),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // The author is measured first and keeps its width; the
                        // flair takes what is left and ellipsizes. (A weighted
                        // author next to an unweighted flair got no width at all
                        // when the flair was long or the text large.)
                        Text(
                            text = comment.author,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        // ISSUE34_USER_TAGS_V1
                        state.userTagFor(comment.author)?.let { authorTag ->
                            Spacer(Modifier.width(5.dp))
                            UserTagChip(
                                tag = authorTag,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .hiddenWhenNarrowerThan(AuthorFlairMinVisibleWidth),
                            )
                        }
                        if (
                            comment.authorFlairText != null ||
                            comment.authorFlairRichText.isNotEmpty()
                        ) {
                            Spacer(Modifier.width(5.dp))
                            AuthorFlairBadge(
                                text = comment.authorFlairText.orEmpty(),
                                richText = comment.authorFlairRichText,
                                textColor =
                                    comment.authorFlairTextColor,
                                backgroundColor =
                                    comment.authorFlairBackgroundColor,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .hiddenWhenNarrowerThan(AuthorFlairMinVisibleWidth),
                            )
                        }
                    }
                }
            if (comment.isOp) {
                Spacer(Modifier.width(5.dp))
                CommentRoleBadge("OP")
            }
            if (comment.isModerator) {
                Spacer(Modifier.width(5.dp))
                CommentRoleBadge("MOD")
            }
            // ISSUE226_REMOVED_COMMENT_IS_MARKED_V1
            if (comment.removedByModerator) {
                Spacer(Modifier.width(5.dp))
                RemovedCommentBadge()
            }
            if (isNew) {
                Spacer(Modifier.width(5.dp))
                NewCommentBadge("NEW")
            }
            Spacer(Modifier.width(5.dp))
            Text(
                text = if (compact || state.voteControlMode == VoteControlMode.COMPACT) {
                    "${compactNumber(displayedUpvotes)} · $displayedTime"
                } else {
                    displayedTime
                },
                maxLines = 1,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (comment.award != null) {
                Spacer(Modifier.width(5.dp))
                Text(comment.award, color = MaterialTheme.colorScheme.tertiary)
            }
            // A11Y01A11_COMMENT_THREAD_TARGET_V1
            // COMMENTSTYLE_COMPACT_V1: the whole header collapses a compact comment; the 48 dp
            // button is what made one-line comments so tall.
            if (!compact) IconButton(
                onClick = { onToggleComment(comment.id) },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    if (collapsed) Symbols.ExpandMore else Symbols.ExpandLess,
                    contentDescription = if (collapsed) stringResource(R.string.all_expand_thread) else stringResource(R.string.all_collapse_thread),
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        if (
            !compact &&
            when (state.commentHierarchyStyle) {
                CommentHierarchyStyle.GUIDE_LINES ->
                    commentDepthShowsReplyContext(comment.depth, state.commentIndentSize.stepDp)
                CommentHierarchyStyle.PARENT_CONNECTORS -> commentViewportShowsReplyContext(comment.depth)
            } &&
            !threadVisual?.parentAuthor.isNullOrBlank()
        ) {
            val replyingToDescription = stringResource(R.string.post_replying_to, threadVisual.parentAuthor.orEmpty())
            Text(
                text = "↳ ${threadVisual.parentAuthor}",
                modifier = Modifier
                    .padding(top = 4.dp, start = 2.dp)
                    .semantics { contentDescription = replyingToDescription },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(!collapsed) {
            Column {
                if (deletedAuthorUnavailableVisible) {
                    ErrorNotice(
                        presentation = ErrorPresentation(
                            kind = ErrorPresentationKind.INLINE,
                            title = stringResource(R.string.feed_account_unavailable),
                            message = stringResource(R.string.all_this_reddit_account_is_no_longer_available),
                        ),
                        modifier = Modifier.padding(top = 6.dp, end = 6.dp),
                        onAction = {},
                    )
                }
                if (comment.body.isNotBlank()) {
                    CommentContent(
                        source = comment.body,
                        selectable = true, // ISSUE235_LONG_PRESS_SELECTS_TEXT_V1
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (compact) {
                                    // A tap shows or hides the actions; the header collapses.
                                    Modifier.clickable { compactActionsShown = !compactActionsShown }
                                } else if (state.commentCollapseMode.collapsesFromComment) {
                                    Modifier.clickable { onToggleComment(comment.id) }
                                } else {
                                    Modifier
                                },
                            )
                            .padding(top = if (compact) 2.dp else 6.dp, end = if (compact) 0.dp else 6.dp)
                            // ISSUE226_REMOVED_COMMENT_STANDS_OUT_V1: still readable, but quieter.
                            .alpha(if (comment.removedByModerator) 0.7f else 1f),
                        onMediaClick = { media ->
                            state.openCommentMedia(
                                commentId = comment.id,
                                media = media,
                            )
                        },
                        highlight = findHighlight,
                    )
                }
                comment.inlineMedia?.let { media ->
                    InlineCommentMedia(
                        media = media,
                        playing = state.activeAnimatedMediaId == comment.id,
                        modifier = Modifier
                            .padding(top = 9.dp)
                            .clip(MaterialTheme.shapes.medium)
                            // ISSUE219_INLINE_GIF_TOGGLE_IS_LABELLED_V1
                            .clickable(
                                onClickLabel = stringResource(if (state.activeAnimatedMediaId == comment.id) R.string.comp_gif_pause else R.string.comp_gif_play),
                                role = Role.Button,
                            ) {
                                state.setActiveAnimatedMedia(
                                    if (state.activeAnimatedMediaId == comment.id) null else comment.id,
                                )
                            },
                    )
                }
                comment.localMediaUri?.let { mediaUri ->
                    LocalUriMedia(
                        uri = mediaUri,
                        mimeType = comment.localMediaMimeType,
                        contentDescription = stringResource(R.string.feed_comment_media),
                        modifier = Modifier
                            .padding(top = 9.dp, end = 6.dp)
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(MaterialTheme.shapes.medium),
                    )
                }
                comment.codeSample?.let { CodeBlock(it) }
                // COMPACT_VOTES_V1 (fork): a compact comment keeps its vote buttons visible; the
                // full action row (reply, copy, share, ...) still waits for a tap.
                if (compact && !compactActionsShown && state.compactCommentVoteButtons) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Reply, then Share, then the votes at the edge; icons only.
                        SmallCommentAction(
                            icon = Symbols.Reply,
                            label = "",
                            contentDescription = "Reply",
                            enabled = state.localMutationsAllowed || state.activeAccountIsAuthenticated,
                            onClick = { onReply(comment) },
                        )
                        SmallCommentAction(
                            icon = Symbols.Share,
                            label = "",
                            contentDescription = "Share comment",
                            onClick = { shareCommentLink(context, post, comment.id, notices) },
                        )
                        VoteControl(
                            score = displayedUpvotes,
                            vote = vote,
                            mode = state.voteControlMode,
                            palette = state.voteColorPalette,
                            enabled = state.commentVoteControlEnabled(comment),
                            onUpvote = { state.vote(comment, 1) },
                            onDownvote = { state.vote(comment, -1) },
                        )
                    }
                }
                if (!compact || compactActionsShown) CommentActionRow(
                    placement = state.commentActionPlacement,
                    score = displayedUpvotes,
                    vote = vote,
                    voteColorPalette = state.voteColorPalette,
                    voteControlMode = state.voteControlMode,
                    onUpvote = { state.vote(comment, 1) },
                    onDownvote = { state.vote(comment, -1) },
                    onReply = { onReply(comment) },
                    // ISSUE300_ONE_COPY_ENTRY_OPENS_A_SHEET_V1
                    onCopy = { copySheetVisible = true },
                    onShare = { shareCommentLink(context, post, comment.id, notices) },
                    showSaveAction = state.activeAccountIsAuthenticated,
                    saved = state.effectiveCommentSaved(comment),
                    saveEnabled = state.commentSaveControlEnabled(comment),
                    onSave = { state.toggleSaved(comment) },
                    canEdit = state.activeAccountIsAuthenticated && ownActions.canEdit && hasRedditCommentId,
                    onEdit = { onEdit(comment) },
                    canDelete = state.activeAccountIsAuthenticated && ownActions.canDelete,
                    onDelete = { onDelete(comment) },
                    showReportAction = state.activeAccountIsAuthenticated,
                    reportEnabled = state.contentReportControlEnabled(),
                    onReport = { reportDialogVisible = true },
                    voteActionsEnabled = state.commentVoteControlEnabled(comment),
                    replyEnabled = state.localMutationsAllowed ||
                        state.activeAccountIsAuthenticated,
                    moderatorReportTarget = moderatorReportTargetOrNull(
                        if (comment.id.startsWith("t1_")) comment.id else "t1_${comment.id}",
                        post.community,
                        postHint = post.id,
                    ),
                )
                if (copySheetVisible) {
                    CopySheet(
                        content = commentCopySheetContent(
                            body = comment.body,
                            redditLink = canonicalRedditCommentUrl(post, comment.id),
                        ),
                        onDismiss = { copySheetVisible = false },
                    )
                }
                if (reportDialogVisible) {
                    RedditContentReportDialog(
                        communityName = post.community,
                        targetKind = RedditReportTargetKind.COMMENT,
                        state = state,
                        onDismiss = { reportDialogVisible = false },
                        onReport = { reason ->
                            reportDialogVisible = false
                            state.report(comment, reason)
                        },
                    )
                }

            }
        }
        }
        if (collapsed) {
            val hiddenReplies = comment.descendantCount()
            Text(
                when {
                    newReplies > 0 ->
                        pluralStringResource(R.plurals.comment_new_replies_hidden, newReplies, newReplies, hiddenReplies)
                    hiddenReplies == 0 -> stringResource(R.string.comment_collapsed)
                    else ->
                        pluralStringResource(R.plurals.comment_collapsed_replies_hidden, hiddenReplies, hiddenReplies)
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (newReplies > 0) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                // ISSUE219_COLLAPSED_COMMENT_ROW_IS_A_LABELLED_TARGET_V1: 48 dp tall
                // and says what it does.
                modifier = Modifier
                    .clickable(onClickLabel = stringResource(R.string.feed_expand_comment), role = Role.Button) {
                        onToggleComment(comment.id)
                    }
                    .heightIn(min = 48.dp)
                    .wrapContentHeight(Alignment.CenterVertically)
                    .padding(vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun MoreRepliesRow(
    comment: Comment,
    loading: Boolean,
    failed: Boolean,
    failureDetails: io.github.brealorg.subshell.data.error.FailureDetails?,
    fullDiscussionReady: Boolean,
    fullDiscussionLoading: Boolean,
    onRetry: (Comment) -> Unit,
    loadingFence: CommentHydrationCommitFence? = null,
) {
    // AUDIT298C_LOADING_ROW_STAYS_QUIET_V1 (owner: "veldig mye loading more
    // comments, slitsomt å lese"): an automatic load stays a 1dp row for
    // COMMENT_LOADING_ROW_QUIET_MS (most finish by then); one reached from
    // below never grows (its comments go in above the screen, and a growing
    // row above the reader pushed the rows being read). A Retry shows at once.
    var loadingShown by remember(comment.id, loading) { mutableStateOf(!loading) }
    LaunchedEffect(comment.id, loading) {
        if (loading && !loadingShown) {
            kotlinx.coroutines.delay(COMMENT_LOADING_ROW_QUIET_MS)
            loadingShown = true
        }
    }
    val quietLoad = loading && !failed && loadingFence?.userInitiated != true &&
        (loadingFence?.reachedFromBelow == true || !loadingShown)
    if (
        quietLoad ||
        !commentTransportMoreRowVisible(
            fullDiscussionReady = fullDiscussionReady,
            fullDiscussionLoading = fullDiscussionLoading,
            loading = loading,
            failed = failed,
        )
    ) {
        // UIPOST04_SEAMLESS_MORE_REPLIES_V1: an idle node stays invisible;
        // automatic loading fetches it, also when it is already on screen.
        Spacer(Modifier.fillMaxWidth().height(1.dp))
        return
    }
    val label = when {
        !fullDiscussionReady && fullDiscussionLoading -> stringResource(R.string.all_loading_full_discussion)
        !fullDiscussionReady -> stringResource(R.string.all_full_discussion_unavailable)
        loading -> stringResource(R.string.all_loading_replies)
        failed -> io.github.brealorg.subshell.ui.error.redditMoreRepliesFailedLabel(failureDetails).asString()
        else -> stringResource(R.string.all_loading_replies)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = (commentViewportInsetDp(comment.depth) + 18).dp,
                top = 9.dp,
                end = 8.dp,
                bottom = 7.dp,
            )
            .then(
                // LOWUI7_TOUCH_TARGETS_ARE_48DP_V1 (OCB-244): the Retry row is a
                // 48dp button.
                if (failed && fullDiscussionReady && !loading) {
                    Modifier
                        .heightIn(min = 48.dp)
                        .clickable(onClickLabel = stringResource(R.string.feed_retry), role = Role.Button) { onRetry(comment) }
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading || (!fullDiscussionReady && fullDiscussionLoading)) {
            InlineProgressIndicator()
            Spacer(Modifier.width(9.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = when {
                failed -> MaterialTheme.colorScheme.error
                loading -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun NewCommentBadge(label: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            // ISSUE218: content on primaryContainer is onPrimaryContainer.
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun RemovedCommentBadge() {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.error,
    ) {
        Text(
            stringResource(R.string.all_removed),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onError,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun CommentRoleBadge(label: String) {
    Surface(
        shape = CircleShape,
        color = if (label == "MOD") MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

private fun Comment.descendantCount(): Int = children.sumOf { child ->
    if (child.isMoreRepliesNode) {
        child.moreCount
    } else {
        1 + child.descendantCount()
    }
}

private fun encodeCommentIdToken(ids: Set<String>): String = ids.sorted().joinToString("\n")

private fun decodeCommentIdToken(encoded: String): Set<String> = encoded
    .lineSequence()
    .map(String::trim)
    .filter(String::isNotEmpty)
    .toCollection(linkedSetOf())

@Composable
private fun CodeBlock(sample: CodeSample) {
    val context = LocalContext.current
    val notices = LocalViewportErrorHostState.current
    val codeFontFamily = LocalCodeFontFamily.current
    val scrollState = androidx.compose.foundation.rememberScrollState()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, end = 6.dp, bottom = 4.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = MaterialTheme.shapes.small,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, top = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    sample.language,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = codeFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("${sample.language} code", sample.source))
                        notices.noticeCopied(UiText.Resource(R.string.nt_copied_what_code))
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Icon(Symbols.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.feed_copy))
                }
            }
            SelectionContainer {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(scrollState)
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                ) {
                    Text(
                        sample.source,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = codeFontFamily),
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
// COMMENTSAVE01A2_COMMENT_OVERFLOW_SAVE_ACTION_V1
private fun CommentActionRow(
    placement: CommentActionPlacement,
    score: Int,
    vote: Int,
    voteColorPalette: VoteColorPalette,
    voteControlMode: VoteControlMode,
    onUpvote: () -> Unit,
    onDownvote: () -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    showSaveAction: Boolean,
    saved: Boolean,
    saveEnabled: Boolean,
    onSave: () -> Unit,
    canEdit: Boolean,
    onEdit: () -> Unit,
    canDelete: Boolean,
    onDelete: () -> Unit,
    showReportAction: Boolean,
    reportEnabled: Boolean,
    onReport: () -> Unit,
    voteActionsEnabled: Boolean,
    replyEnabled: Boolean,
    moderatorReportTarget: ModeratorReportTarget? = null,
) {
    val actions: @Composable () -> Unit = {
        VoteControl(
            score = score,
            vote = vote,
            mode = voteControlMode,
            palette = voteColorPalette,
            enabled = voteActionsEnabled,
            onUpvote = onUpvote,
            onDownvote = onDownvote,
        )
        SmallCommentAction(
            icon = Symbols.Reply,
            label = stringResource(R.string.feed_reply),
            contentDescription = stringResource(R.string.feed_reply),
            enabled = replyEnabled,
            onClick = onReply,
        )
    }
    var moreMenuExpanded by remember { mutableStateOf(false) }
    var ownCommentSheetVisible by remember { mutableStateOf(false) }
    if (ownCommentSheetVisible) {
        io.github.brealorg.subshell.ui.components.ItemActionsSheet(
            title = stringResource(R.string.feed_your_comment),
            groups = listOf(
                listOfNotNull(
                    io.github.brealorg.subshell.ui.components.SheetAction(stringResource(R.string.all_edit_comment), Symbols.Edit) {
                        onEdit()
                    }.takeIf { canEdit },
                ),
                listOfNotNull(
                    io.github.brealorg.subshell.ui.components.SheetAction(
                        stringResource(R.string.all_delete_comment_2),
                        Symbols.Delete,
                        destructive = true,
                    ) { onDelete() }.takeIf { canDelete },
                ),
            ),
            onDismiss = { ownCommentSheetVisible = false },
        )
    }
    val more: @Composable () -> Unit = {
        Box {
            // A11Y01A11_COMMENT_OPTIONS_TARGET_V1
            IconButton(
                onClick = { moreMenuExpanded = true },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Symbols.MoreVert,
                    contentDescription = stringResource(R.string.feed_comment_options),
                    modifier = Modifier.size(19.dp),
                )
            }
            DropdownMenu(
                expanded = moreMenuExpanded,
                onDismissRequest = { moreMenuExpanded = false },
            ) {
                // ISSUE295_YOUR_COMMENT_ACTIONS_IN_ONE_SHEET_V1 (owner: the same as a
                // post): Edit and Delete are one entry opening a sheet.
                if (canEdit || canDelete) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.feed_your_comment_2)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Symbols.Edit,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            moreMenuExpanded = false
                            ownCommentSheetVisible = true
                        },
                    )
                }
                if (showSaveAction) {
                    // COMMENTSAVE01A3_COMMENT_SAVE_ICON_CONSISTENCY_V1
                    DropdownMenuItem(
                        text = {
                            Text(if (saved) stringResource(R.string.all_unsave_comment) else stringResource(R.string.all_save_comment))
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (saved) {
                                    Symbols.BookmarkFilled
                                } else {
                                    Symbols.Bookmark
                                },
                                contentDescription = null,
                                tint = if (saved) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        },
                        enabled = saveEnabled,
                        onClick = {
                            moreMenuExpanded = false
                            onSave()
                        },
                    )
                }
                // ISSUE295_ONE_MODERATE_ENTRY_OPENS_A_SHEET_V1: reports, approve,
                // remove, spam, lock and distinguish are in the sheet it opens.
                io.github.brealorg.subshell.ui.components.ModeratorMenuItem(
                    target = moderatorReportTarget,
                    onDismissMenu = { moreMenuExpanded = false },
                )
                if (showReportAction) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.feed_report_comment)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Symbols.Flag,
                                contentDescription = null,
                            )
                        },
                        enabled = reportEnabled,
                        onClick = {
                            moreMenuExpanded = false
                            onReport()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.feed_share_comment)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Symbols.Share,
                            contentDescription = null,
                        )
                    },
                    onClick = {
                        moreMenuExpanded = false
                        onShare()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(COPY_MENU_ENTRY_LABEL)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Symbols.ContentCopy,
                            contentDescription = null,
                        )
                    },
                    onClick = {
                        moreMenuExpanded = false
                        onCopy()
                    },
                )
                // COMMENTSAVE01A31_COMMENT_OVERFLOW_ICON_SYSTEM_V1: every entry has a
                // leading icon. ISSUE295_MENU_OFFERS_ONLY_WHAT_THE_CARD_DOES_NOT_V1:
                // "Collapse thread" is gone; a tap on the comment (or its header,
                // by the setting) already collapses it.
            }
        }
    }

    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        when (placement) {
            CommentActionPlacement.LEFT -> {
                actions()
                more()
                Spacer(Modifier.weight(1f))
            }
            CommentActionPlacement.BALANCED -> {
                actions()
                Spacer(Modifier.weight(1f))
                more()
            }
            CommentActionPlacement.RIGHT -> {
                Spacer(Modifier.weight(1f))
                actions()
                more()
            }
        }
    }
}

@Composable
private fun SmallCommentAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Icon(
            icon,
            // LOWUI7_NO_DOUBLE_READOUTS_V1 (OCB-245): a visible label is enough.
            contentDescription = contentDescription.takeUnless { it == label },
            modifier = Modifier.size(17.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (label.isNotEmpty()) {
            Spacer(Modifier.width(4.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val COMMENT_NAV_LOG_TAG = "SubshellCommentNav"
private const val FOCUSED_COMMENT_OFFSET_TOLERANCE_DP = 24
private const val FOCUSED_COMMENT_OFFSET_MAX_PASSES = 4
private const val FOCUSED_COMMENT_LAYOUT_IDENTITY_MAX_PASSES = 4
private const val FOCUSED_COMMENT_PULSE_START_ALPHA = 0.12f
private const val FOCUSED_COMMENT_PERSISTENT_SHADE_ALPHA = 0.10f
private const val FOCUSED_COMMENT_PERSISTENT_OUTLINE_ALPHA = 0.58f
private const val FOCUSED_COMMENT_PULSE_DURATION_MS = 900
private const val FOCUSED_COMMENT_ACQUIRE_STEP_TIMEOUT_MS = 2_500L
private const val FOCUSED_COMMENT_MATERIALIZE_TIMEOUT_MS = 2_500L
private const val FOCUSED_COMMENT_CANONICAL_STABILIZE_TIMEOUT_MS = 4_000L
private const val FOCUSED_COMMENT_STATE_POLL_MS = 16L
private const val FOCUSED_COMMENT_MAX_ACQUIRE_STEPS = 8
private const val FOCUSED_COMMENT_IN_FLIGHT_WAIT_MS = 30_000L
private const val FOCUSED_COMMENT_OPENING_INDICATOR_DELAY_MS = 160L

/** A reply the user asked for while another unsent draft exists (comment null = the post). */
internal data class CommentComposerRequest(val comment: Comment?)

internal fun unsentCommentDraftConflictText(
    existing: CommentComposerDraft?,
    currentPostId: String,
    writtenWithAnotherAccount: Boolean,
): UiText {
    // TRANSLATE14: one whole sentence per place and account.
    if (existing == null) return UiText.Resource(R.string.scr_unsent_reply)
    return when {
        existing.target.postId != currentPostId -> UiText.Resource(
            if (writtenWithAnotherAccount) R.string.scr_unsent_reply_other_post_other_account else R.string.scr_unsent_reply_other_post,
        )
        existing.target.isPostTarget -> UiText.Resource(
            if (writtenWithAnotherAccount) R.string.scr_unsent_reply_this_post_other_account else R.string.scr_unsent_reply_this_post,
        )
        else -> UiText.Resource(
            if (writtenWithAnotherAccount) R.string.scr_unsent_reply_to_user_other_account else R.string.scr_unsent_reply_to_user,
            existing.target.parentAuthor ?: "unknown",
        )
    }
}

// COMPOSER14_COMMENT_EDIT_KEPT_V1: the last copy of the comment being edited.
internal class EditingCommentMemory {
    private var last: Comment? = null

    fun keep(found: Comment?): Comment? {
        if (found != null) last = found
        return found ?: last
    }
}

// ISSUE96_CANCEL_WAITING_AUTHORIZATION_V1: the delete dialogs used to lock
// every way out while waiting for the browser (no timeout). Only deleting
// (and reading a post back after an unknown outcome) keeps them open.
internal fun postDeleteCloseLocked(phase: PostDeletePhase): Boolean =
    phase == PostDeletePhase.SENDING || phase == PostDeletePhase.CHECKING

internal fun commentDeleteCloseLocked(phase: CommentDeletePhase): Boolean =
    phase == CommentDeletePhase.SENDING

// ISSUE22_COMMENT_AUTHOR_AVATARS_SETTING_V1: the thread shows an author's
// avatar only while "Show comment avatars" is on; off, the letter stays.
internal fun commentRowAvatarUri(state: SubshellState, author: String): String? =
    if (state.showCommentAvatars) state.avatarUriForAuthor(author) else null

// ISSUE285_THREAD_COLOURS_V1: the card behind a top-level comment's thread and its lines.
// COMMENTSTYLE_COMPACT_V1: a line every 12 dp, up to 10 levels; deeper replies stay at level 10.
internal const val COMPACT_COMMENT_INDENT_DP = 12
internal const val COMPACT_COMMENT_LINE_BASE_DP = 4
internal const val COMPACT_COMMENT_MAX_LEVELS = 10
internal const val THREAD_CARD_INSET_DP = 6
internal const val THREAD_CARD_RADIUS_DP = 14
internal const val THREAD_CARD_EDGE_DP = 4
private const val THREAD_CARD_GAP_DP = 10
internal const val THREAD_LINE_DP = 3
private const val THREAD_RAIL_SHIFT_DP = 10

/** Warm at the thread's first lane to cold deeper down. */
internal val THREAD_DEPTH_COLOURS = listOf(
    Color(0xFFF2685B),
    Color(0xFFFF9F43),
    Color(0xFFE8CE4A),
    Color(0xFF5FC98A),
    Color(0xFF5AA9FF),
)

/**
 * ISSUE285_THREAD_COLOURS_ONLY_WITH_GUIDE_LINES_V1: what the thread card changes around a comment row, from
 * the one effective choice. With the card the rows are square, have no dividers and leave a gap between
 * threads; without it they are exactly what comments always were.
 */
internal data class CommentThreadChrome(val card: Boolean) {
    val squareRows: Boolean get() = card
    val rowDividers: Boolean get() = !card
    val gapBetweenThreads: Boolean get() = card
}

internal fun commentThreadChrome(colours: CommentThreadColours): CommentThreadChrome =
    CommentThreadChrome(card = colours != CommentThreadColours.OFF)
