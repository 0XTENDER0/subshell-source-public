package io.github.brealorg.subshell.ui.screens

import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import io.github.brealorg.subshell.ui.components.postBodyMentions
import io.github.brealorg.subshell.ui.components.MentionSuggestions
import io.github.brealorg.subshell.data.account.RedditPeopleSearchUiState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.data.account.POST_EDIT_TEXT_MAX_CHARS
import io.github.brealorg.subshell.data.account.PostEditFailureKind
import io.github.brealorg.subshell.data.account.PostEditPhase
import io.github.brealorg.subshell.data.account.PostEditRequest
import io.github.brealorg.subshell.data.account.PostEditUiState
import io.github.brealorg.subshell.data.account.normalizePostEditFullname
import io.github.brealorg.subshell.model.redditSourceMarkdown
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.ui.ChromeBehavior
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.components.ErrorNotice
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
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
import io.github.brealorg.subshell.ui.components.RouteTopBar
import io.github.brealorg.subshell.ui.components.editHasUnsavedChanges
import androidx.compose.foundation.BorderStroke
import io.github.brealorg.subshell.ui.components.rememberRouteTopBarScrollBehavior
import io.github.brealorg.subshell.ui.error.ErrorActionKind
import io.github.brealorg.subshell.ui.error.postEditErrorPresentation
import io.github.brealorg.subshell.ui.symbols.Symbols
import io.github.brealorg.subshell.ui.app.predictiveBackPage
import io.github.brealorg.subshell.ui.app.rememberPredictiveBackPage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostEditScreen(
    post: Post,
    state: SubshellState,
    editState: PostEditUiState,
    onSubmitEdit: (PostEditRequest) -> Unit,
    onAuthorizeEdit: () -> Unit,
    onCancelAuthorization: () -> Unit,
    onResetEditState: () -> Unit,
    onSaved: (String) -> Unit,
    onClose: () -> Unit,
    onCheckAgain: () -> Unit = {},
    modifier: Modifier = Modifier,
    // ISSUE229_POST_BODY_MENTIONS_V1
    mentionSearchState: RedditPeopleSearchUiState = RedditPeopleSearchUiState(),
    onSearchMentions: (String) -> Unit = {},
) {
    val accountStableId = state.activeAccountId
    val postFullname = normalizePostEditFullname(post.id)
    val scopedState = if (editState.matches(accountStableId, postFullname)) {
        editState
    } else {
        PostEditUiState()
    }
    // COMPOSE01A1_SHARED_EDITOR_V1: the same field, dock and preview as the
    // post composer.
    // ISSUE8_INLINE_REDDIT_MEDIA_V1: the editor holds Reddit's own text, so
    // images, Giphy and emotes go back exactly as Reddit wrote them.
    val sourceBody = remember(post.body) { post.body.redditSourceMarkdown() }
    val editor = rememberTextFieldState(initialText = sourceBody)
    val body = editor.text.toString()
    var previewVisible by rememberSaveable(post.id, accountStableId) { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    // POSTEDIT02_EDITOR_LOCKED_WHILE_IN_FLIGHT_V1: while authorizing, sending
    // or checking, the text already belongs to the request; edits would not
    // reach Reddit.
    val inputLocked = scopedState.inProgress
    val markdownWords = markdownPlaceholders()
    fun applyFormat(action: MarkdownAction) {
        if (inputLocked) return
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
    // LOWUI8_POST_EDIT_KEEPS_LEADING_INDENTATION_V1 (OCB-319): only the end is trimmed.
    val normalizedBody = body.trimEnd()
    val changed = normalizedBody != sourceBody.trimEnd()
    // POSTEDIT01_NO_RESEND_WHILE_UNCONFIRMED_V1: after an unknown outcome
    // only Check again (a read) is offered; Save would send the edit again.
    val awaitingCheck = scopedState.phase == PostEditPhase.FAILED &&
        scopedState.failureKind == PostEditFailureKind.OUTCOME_UNKNOWN
    val canSave = !scopedState.inProgress &&
        !awaitingCheck &&
        body.length <= POST_EDIT_TEXT_MAX_CHARS &&
        changed
    // POSTEDIT01_CLOSE_DURING_AUTHORIZATION_V1: waiting for Reddit's
    // authorization is not a write in flight; closing cancels it.
    val authorizing = scopedState.phase == PostEditPhase.AUTHORIZING ||
        scopedState.phase == PostEditPhase.AWAITING_CALLBACK
    val closeEnabled = !scopedState.inProgress || authorizing

    fun submit() {
        val text = normalizedBody
        onSubmitEdit(
            PostEditRequest(
                accountStableId = accountStableId,
                postFullname = postFullname,
                postAuthor = post.author,
                text = text,
            ),
        )
    }

    LaunchedEffect(scopedState.phase, scopedState.completionRevision) {
        if (scopedState.phase == PostEditPhase.SUCCEEDED) {
            // POSTEDIT01_SAVED_TEXT_IS_SENT_TEXT_V1
            onSaved(scopedState.savedText ?: body.trimEnd())
        }
    }

    // SUBSHELL_COMPOSE05_EDIT_DISCARD_CONFIRM_V1: closing with unsaved edits
    // asks first; there is no draft to fall back on.
    var discardConfirmVisible by rememberSaveable(post.id, accountStableId) { mutableStateOf(false) }
    fun close() {
        onCancelAuthorization()
        onResetEditState()
        onClose()
    }
    fun requestClose() {
        if (editHasUnsavedChanges(sourceBody, body)) discardConfirmVisible = true else close()
    }
    // LOWUI8_BACK_WAITS_FOR_THE_EDIT_V1 (OCB-231): while the edit is sent or
    // checked, Back is swallowed (as the close button is disabled) instead of
    // falling through to close the post before the result is applied.
    // ISSUE249_IN_SCREEN_PAGES_FOLLOW_THE_BACK_GESTURE_V1: without unsaved
    // edits and nothing in flight, Back closes with the gesture's preview.
    val closesDirectly = closeEnabled && !editHasUnsavedChanges(sourceBody, body)
    val pageBack = rememberPredictiveBackPage(enabled = closesDirectly, onBack = ::close)
    BackHandler(enabled = !closesDirectly) {
        if (closeEnabled) requestClose()
    }
    if (discardConfirmVisible) {
        ComposerDiscardChangesDialog(
            message = R.string.comp_edits_lost_post,
            onKeepEditing = { discardConfirmVisible = false },
            onDiscard = {
                discardConfirmVisible = false
                close()
            },
        )
    }

    val routeTopBarScroll = rememberRouteTopBarScrollBehavior(ChromeBehavior.ALWAYS_SHOW)
    Scaffold(
        modifier = modifier
            .predictiveBackPage(pageBack)
            .fillMaxSize()
            .imePadding()
            .nestedScroll(routeTopBarScroll.nestedScrollConnection),
        topBar = {
            RouteTopBar(
                scrollBehavior = routeTopBarScroll,
                title = { Text(stringResource(R.string.scr_edit_post)) },
                navigationIcon = {
                    IconButton(
                        enabled = closeEnabled,
                        onClick = ::requestClose,
                    ) {
                        Icon(
                            Symbols.ArrowBack,
                            contentDescription = stringResource(R.string.scr_close_post_editor),
                        )
                    }
                },
                actions = {
                    ComposerPrimaryAction(
                        text = when (scopedState.phase) {
                            PostEditPhase.SENDING -> stringResource(R.string.all_saving_2)
                            PostEditPhase.CHECKING -> stringResource(R.string.all_checking)
                            else -> stringResource(R.string.all_save)
                        },
                        enabled = canSave,
                        onClick = ::submit,
                    )
                },
            )
        },
        bottomBar = {
            Column {
                // ISSUE229_POST_BODY_MENTIONS_V1
                if (!inputLocked) {
                    MentionSuggestions(
                        state = editor,
                        mentions = postBodyMentions(
                            accountStableId = accountStableId,
                            authenticated = state.activeAccountIsAuthenticated,
                            searchState = mentionSearchState,
                            onSearch = onSearchMentions,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                ComposerFormattingDock(
                    state = editor,
                    onFormat = ::applyFormat,
                    onReturnToEditor = {
                        previewVisible = false
                        focusRequester.requestFocus()
                    },
                    enabled = !inputLocked,
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // COMPOSE06: the fixed title mirrors the Body field (same header
            // style, outlined surface in the editor's shape and text style).
            Text(stringResource(R.string.scr_title), style = MaterialTheme.typography.titleMedium)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 9.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(
                    post.title,
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            ComposerContextNote(
                if (post.kind == PostKind.TEXT) {
                    stringResource(R.string.all2_only_the_body_of_this_reddit_post)
                } else {
                    stringResource(R.string.all2_controlled_test_only_the_markdown_body_is)
                },
                modifier = Modifier.padding(top = 8.dp),
            )
            // label = { Text("Post body") } is now the editor's placeholder; the
            // POST_EDIT_TEXT_MAX_CHARS limit gates Save and colours the counter.
            ComposerBodyHeader(
                title = stringResource(R.string.scr_body),
                length = body.length,
                maxLength = POST_EDIT_TEXT_MAX_CHARS,
                previewVisible = previewVisible,
                onTogglePreview = { previewVisible = !previewVisible },
                modifier = Modifier.padding(top = 12.dp),
            )
            if (previewVisible) {
                MarkdownComposerPreview(
                    text = body,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp),
                )
            } else {
                PostStyleComposerEditor(
                    state = editor,
                    placeholder = stringResource(R.string.scr_share_the_details),
                    focusRequester = focusRequester,
                    onFormat = ::applyFormat,
                    onMediaReceived = {},
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 8,
                    maxLines = 24,
                    inputLocked = inputLocked,
                )
            }

            when (scopedState.phase) {
                PostEditPhase.IDLE,
                PostEditPhase.SUCCEEDED,
                -> Unit

                PostEditPhase.AUTHORIZATION_REQUIRED -> {
                    Text(
                        stringResource(R.string.all_reddit_s_edit_permission_is_required_before),
                        modifier = Modifier.padding(top = 12.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onAuthorizeEdit,
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        Text(stringResource(R.string.scr_authorize_reddit))
                    }
                }

                PostEditPhase.AUTHORIZING,
                PostEditPhase.AWAITING_CALLBACK,
                PostEditPhase.SENDING,
                PostEditPhase.CHECKING,
                -> {
                    Text(
                        when (scopedState.phase) {
                            PostEditPhase.SENDING -> stringResource(R.string.all_saving_post_body_to_reddit)
                            PostEditPhase.CHECKING -> stringResource(R.string.all_checking_reddit_for_your_edit)
                            PostEditPhase.AUTHORIZING -> stringResource(R.string.all_opening_reddit_authorization)
                            else -> stringResource(R.string.all_waiting_for_reddit_authorization)
                        },
                        modifier = Modifier.padding(top = 12.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CircularProgressIndicator(
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    if (authorizing) {
                        TextButton(
                            onClick = onCancelAuthorization,
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            Text(stringResource(R.string.scr_cancel_authorization))
                        }
                    }
                }

                PostEditPhase.FAILED -> {
                    ErrorNotice(
                        presentation = postEditErrorPresentation(scopedState),
                        diagnosticScopeKey = "post_edit",
                        modifier = Modifier.padding(top = 12.dp),
                        onAction = { action ->
                            // H2_POST_EDIT_CHECK_AGAIN_READS_ONLY_V1
                            if (action == ErrorActionKind.RETRY) {
                                if (scopedState.failureKind == PostEditFailureKind.OUTCOME_UNKNOWN) onCheckAgain() else submit()
                            }
                        },
                    )
                }
            }
        }
    }
}
