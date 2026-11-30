package io.github.brealorg.subshell.ui.screens

import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import io.github.brealorg.subshell.data.account.COMMENT_EDIT_TEXT_MAX_CHARS
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.data.RedditCommentSort
import io.github.brealorg.subshell.data.account.CommentEditFailureKind
import io.github.brealorg.subshell.data.account.CommentEditPhase
import io.github.brealorg.subshell.data.account.CommentEditRequest
import io.github.brealorg.subshell.data.account.CommentEditUiState
import io.github.brealorg.subshell.data.account.normalizeCommentEditFullname
import io.github.brealorg.subshell.model.redditSourceMarkdown
import io.github.brealorg.subshell.model.Comment
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.ui.ChromeBehavior
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.components.RouteTopBar
import io.github.brealorg.subshell.ui.components.rememberRouteTopBarScrollBehavior
import io.github.brealorg.subshell.ui.error.ErrorActionKind
import io.github.brealorg.subshell.ui.error.commentEditErrorPresentation
import io.github.brealorg.subshell.ui.components.ErrorNotice
import androidx.compose.ui.text.TextRange
import io.github.brealorg.subshell.ui.MarkdownAction
import io.github.brealorg.subshell.ui.applyMarkdownAction
import io.github.brealorg.subshell.ui.markdownPlaceholders
import io.github.brealorg.subshell.ui.components.ComposerBodyHeader
import io.github.brealorg.subshell.ui.components.ComposerFormattingDock
import io.github.brealorg.subshell.ui.components.MarkdownComposerPreview
import io.github.brealorg.subshell.ui.components.PostStyleComposerEditor
import io.github.brealorg.subshell.ui.components.ComposerPrimaryAction
import io.github.brealorg.subshell.ui.components.ComposerContextNote
import io.github.brealorg.subshell.ui.components.ComposerDiscardChangesDialog
import io.github.brealorg.subshell.ui.components.editHasUnsavedChanges
import io.github.brealorg.subshell.ui.symbols.Symbols
import io.github.brealorg.subshell.ui.app.predictiveBackPage
import io.github.brealorg.subshell.ui.app.rememberPredictiveBackPage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommentEditScreen(
    post: Post,
    comment: Comment,
    state: SubshellState,
    commentSort: RedditCommentSort,
    editState: CommentEditUiState,
    onSubmitEdit: (CommentEditRequest) -> Unit,
    onAuthorizeEdit: () -> Unit,
    onCancelAuthorization: () -> Unit,
    onResetEditState: () -> Unit,
    onSaved: () -> Unit,
    onCheckAgain: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val commentFullname = remember(comment.id) {
        runCatching { normalizeCommentEditFullname(comment.id) }.getOrNull()
    } ?: return
    // ISSUE8_INLINE_REDDIT_MEDIA_V1: the editor holds Reddit's own text, so
    // images, Giphy and emotes go back exactly as Reddit wrote them.
    val sourceBody = remember(comment.body) { comment.body.redditSourceMarkdown() }
    val editor = rememberTextFieldState(initialText = sourceBody)
    // COMPOSE01A1_SHARED_EDITOR_V1: the same field, dock and preview as the
    // post composer; no separate plain/markdown mode.
    var previewVisible by rememberSaveable(comment.id) { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val markdownWords = markdownPlaceholders()
    fun applyFormat(action: MarkdownAction) {
        val edit = applyMarkdownAction(
            text = editor.text.toString(),
            selectionStart = editor.selection.start,
            selectionEnd = editor.selection.end,
            action = action,
            placeholders = markdownWords,
        )
        editor.edit {
            replace(0, length, edit.text)
            selection = TextRange(edit.selectionStart, edit.selectionEnd)
        }
    }
    val relevantState = editState.takeIf { candidate ->
        candidate.matches(state.activeAccountId, commentFullname)
    } ?: CommentEditUiState(
        completionRevision = editState.completionRevision,
    )
    // ISSUE92_COMMENT_EDIT_LOCKED_WHILE_SAVING_V1: the request holds the text
    // from Save; what was typed after it was lost when the editor closed on
    // success. Same lock as the post editor (POSTEDIT02).
    val inputLocked = relevantState.inProgress
    fun formatUnlessLocked(action: MarkdownAction) {
        if (!inputLocked) applyFormat(action)
    }
    val body = editor.text.toString()
    // UIPOST03: over the limit Save used to stay enabled and silently do nothing.
    val saveEnabled = commentEditSaveEnabled(
        body = body,
        originalBody = sourceBody,
        idle = relevantState.phase == CommentEditPhase.IDLE,
    )

    fun request(): CommentEditRequest? = runCatching {
        CommentEditRequest(
            accountStableId = state.activeAccountId,
            postId = post.id,
            commentFullname = commentFullname,
            commentAuthor = comment.author,
            text = body,
            sort = commentSort,
        )
    }.getOrNull()

    fun submit() {
        request()?.let(onSubmitEdit)
    }

    // SUBSHELL_COMPOSE05_EDIT_DISCARD_CONFIRM_V1: closing with unsaved edits
    // asks first; there is no draft to fall back on.
    var discardConfirmVisible by rememberSaveable(comment.id) { mutableStateOf(false) }
    fun requestClose() {
        if (editHasUnsavedChanges(sourceBody, body)) discardConfirmVisible = true else onClose()
    }
    // ISSUE249_IN_SCREEN_PAGES_FOLLOW_THE_BACK_GESTURE_V1: without unsaved
    // edits Back closes with the gesture's preview; with them it asks first.
    val unsavedEdits = editHasUnsavedChanges(sourceBody, body)
    val pageBack = rememberPredictiveBackPage(enabled = !unsavedEdits, onBack = onClose)
    BackHandler(enabled = unsavedEdits, onBack = ::requestClose)
    if (discardConfirmVisible) {
        ComposerDiscardChangesDialog(
            message = R.string.comp_edits_lost_comment,
            onKeepEditing = { discardConfirmVisible = false },
            onDiscard = {
                discardConfirmVisible = false
                onClose()
            },
        )
    }

    LaunchedEffect(commentFullname) {
        focusRequester.requestFocus()
    }

    LaunchedEffect(relevantState.completionRevision, relevantState.phase) {
        if (relevantState.phase == CommentEditPhase.SUCCEEDED) {
            onSaved()
        }
    }

    val routeTopBarScroll = rememberRouteTopBarScrollBehavior(ChromeBehavior.ALWAYS_SHOW)
    Scaffold(
        modifier = modifier.predictiveBackPage(pageBack).fillMaxSize()
            .nestedScroll(routeTopBarScroll.nestedScrollConnection),
        topBar = {
            RouteTopBar(
                scrollBehavior = routeTopBarScroll,
                title = { Text(stringResource(R.string.scr_edit_comment)) },
                navigationIcon = {
                    IconButton(onClick = ::requestClose) {
                        Icon(
                            Symbols.ArrowBack,
                            contentDescription = stringResource(R.string.scr_close_comment_editor),
                        )
                    }
                },
                actions = {
                    ComposerPrimaryAction(
                        text = when (relevantState.phase) {
                            CommentEditPhase.SENDING -> stringResource(R.string.all_saving_2)
                            CommentEditPhase.CHECKING -> stringResource(R.string.all_checking)
                            CommentEditPhase.AUTHORIZING,
                            CommentEditPhase.AWAITING_CALLBACK,
                            -> stringResource(R.string.all_authorizing)
                            else -> stringResource(R.string.all_save)
                        },
                        enabled = saveEnabled,
                        onClick = ::submit,
                    )
                },
                // The host (PostScreen) already applies the safe-area padding;
                // the default statusBars inset would stack on top of it, as
                // PostEditScreen's top bar also avoids.
            )
        },
    ) { scaffoldPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding)
                .consumeWindowInsets(scaffoldPadding)
                .fitInside(WindowInsetsRulers.Ime.current),
        ) {
            ComposerContextNote(
                text = stringResource(R.string.scr_editing_your_comment_in_r, post.community),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )

            CommentEditStatus(
                state = relevantState,
                onGrantAccess = onAuthorizeEdit,
                onRetry = ::submit,
                onCheckAgain = onCheckAgain,
                onCancelAuthorization = onCancelAuthorization,
                onDismiss = onResetEditState,
            )

            ComposerBodyHeader(
                title = stringResource(R.string.scr_comment),
                length = body.length,
                maxLength = 10_000,
                previewVisible = previewVisible,
                onTogglePreview = { previewVisible = !previewVisible },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            if (previewVisible) {
                MarkdownComposerPreview(
                    text = body,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            } else {
                PostStyleComposerEditor(
                    state = editor,
                    placeholder = stringResource(R.string.scr_add_a_comment),
                    focusRequester = focusRequester,
                    onFormat = ::formatUnlessLocked,
                    onMediaReceived = {},
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    minLines = 6,
                    maxLines = Int.MAX_VALUE,
                    inputLocked = inputLocked,
                )
            }
            ComposerFormattingDock(
                state = editor,
                onFormat = ::formatUnlessLocked,
                enabled = !inputLocked,
                onReturnToEditor = {
                    previewVisible = false
                    focusRequester.requestFocus()
                },
            )
        }
    }
}

@Composable
private fun CommentEditStatus(
    state: CommentEditUiState,
    onGrantAccess: () -> Unit,
    onRetry: () -> Unit,
    onCheckAgain: () -> Unit,
    onCancelAuthorization: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (state.phase == CommentEditPhase.FAILED) {
        ErrorNotice(
            presentation = commentEditErrorPresentation(state),
            diagnosticScopeKey = "comments_edit",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            onAction = { action ->
                when (action) {
                    // H1_COMMENT_EDIT_CHECK_AGAIN_READS_ONLY_V1
                    ErrorActionKind.RETRY ->
                        if (state.failureKind == CommentEditFailureKind.OUTCOME_UNKNOWN) onCheckAgain() else onRetry()
                    ErrorActionKind.DISMISS -> onDismiss()
                    else -> Unit
                }
            },
        )
        return
    }
    val message = commentEditStatusMessage(state) ?: return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row {
            when (state.phase) {
                CommentEditPhase.AUTHORIZATION_REQUIRED -> {
                    TextButton(onClick = onGrantAccess) {
                        Text(stringResource(R.string.scr_grant_edit_access))
                    }
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.scr_not_now))
                    }
                }
                CommentEditPhase.AUTHORIZING,
                CommentEditPhase.AWAITING_CALLBACK,
                -> TextButton(onClick = onCancelAuthorization) {
                    Text(stringResource(R.string.scr_cancel_authorization))
                }
                // LOWUI4_UNREACHABLE_FAILED_ROW_REMOVED_V1 (OCB-179): FAILED is
                // shown by the ErrorNotice above, which returns first.
                else -> Unit
            }
        }
    }
}

@androidx.compose.runtime.Composable
internal fun commentEditStatusMessage(state: CommentEditUiState): String? =
    when (state.phase) {
        CommentEditPhase.IDLE,
        CommentEditPhase.SUCCEEDED,
        -> null
        CommentEditPhase.AUTHORIZATION_REQUIRED ->
            stringResource(R.string.scr_comment_edit_1)
        CommentEditPhase.AUTHORIZING ->
            stringResource(R.string.scr_comment_edit_2)
        CommentEditPhase.AWAITING_CALLBACK ->
            stringResource(R.string.scr_comment_edit_3)
        CommentEditPhase.SENDING ->
            stringResource(R.string.scr_comment_edit_4)
        CommentEditPhase.CHECKING ->
            stringResource(R.string.scr_comment_edit_5)
        CommentEditPhase.FAILED -> when (state.failureKind) {
            CommentEditFailureKind.CONFIGURATION ->
                stringResource(R.string.scr_comment_edit_6)
            CommentEditFailureKind.ACCOUNT_CHANGED ->
                stringResource(R.string.scr_comment_edit_7)
            CommentEditFailureKind.NOT_OWNER ->
                stringResource(R.string.scr_comment_edit_8)
            CommentEditFailureKind.BROWSER_LAUNCH ->
                stringResource(R.string.scr_comment_edit_9)
            CommentEditFailureKind.CALLBACK ->
                stringResource(R.string.scr_comment_edit_10)
            CommentEditFailureKind.AUTHORIZATION ->
                stringResource(R.string.scr_comment_edit_11)
            CommentEditFailureKind.SESSION ->
                stringResource(R.string.scr_comment_edit_12)
            CommentEditFailureKind.RATE_LIMIT -> state.retryAfterMs
                ?.let { delayMs ->
                    stringResource(R.string.scr_comment_edit_13, ((delayMs + 999L) / 1_000L))
                }
                ?: stringResource(R.string.scr_comment_edit_14)
            CommentEditFailureKind.VALIDATION ->
                stringResource(R.string.scr_comment_edit_15)
            CommentEditFailureKind.API ->
                stringResource(R.string.scr_comment_edit_16)
            CommentEditFailureKind.HTTP,
            CommentEditFailureKind.TRANSPORT,
            -> stringResource(R.string.scr_comment_edit_17)
            CommentEditFailureKind.ALREADY_EDITING ->
                stringResource(R.string.scr_comment_edit_18)
            CommentEditFailureKind.OUTCOME_UNKNOWN ->
                stringResource(R.string.scr_comment_edit_19)
            CommentEditFailureKind.NOT_SAVED ->
                stringResource(R.string.scr_comment_edit_20)
            null -> stringResource(R.string.scr_comment_edit_21)
        }
    }

internal fun commentEditSaveEnabled(body: String, originalBody: String, idle: Boolean): Boolean =
    body.isNotBlank() &&
        body.length <= COMMENT_EDIT_TEXT_MAX_CHARS &&
        body.trim() != originalBody.trim() &&
        idle
