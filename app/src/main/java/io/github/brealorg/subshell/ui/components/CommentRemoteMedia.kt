package io.github.brealorg.subshell.ui.components

import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.model.RemoteCommentMedia
import io.github.brealorg.subshell.model.RemoteCommentMediaKind
import io.github.brealorg.subshell.model.projectCommentContent
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import io.github.brealorg.subshell.ui.symbols.Symbols

/**
 * ISSUE310_COMMENT_PICTURES_FOLLOW_A_SETTING_V1: whether pictures and GIFs in comments
 * load by themselves (Settings › Media & links › Load pictures in comments, read
 * against the network) and whether a GIF plays by itself (video autoplay's answer, as
 * a feed GIF). The default is the behaviour before the setting.
 */
internal data class CommentMediaPolicy(
    val loadAutomatically: Boolean = true,
    val gifsPlay: Boolean = true,
)

internal val LocalCommentMediaPolicy = compositionLocalOf { CommentMediaPolicy() }

/**
 * ISSUE310B_THE_SETTING_IS_FOR_COMMENTS_ONLY_V1 (review 2026-11-21): pictures that are not in
 * a comment (an open post's own text, the preview of the reader's reply) show as before the
 * setting, whatever "Load pictures in comments" says.
 */
@Composable
internal fun PicturesOutsideComments(content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalCommentMediaPolicy provides CommentMediaPolicy(), content)
}

internal const val COMMENT_MEDIA_PLACEHOLDER_TEST_TAG = "comment-media-placeholder"
internal const val COMMENT_GIF_TEST_TAG = "comment-gif"
internal const val COMMENT_PICTURE_TEST_TAG = "comment-picture"

// ISSUE19_INLINE_COMMENT_IMAGE_FULLSCREEN_V1
@Composable
internal fun CommentContent(
    source: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    onMediaClick: (RemoteCommentMedia) -> Unit = {},
    highlight: MarkdownHighlight? = null,
    selectable: Boolean = false,
) {
    val projection = remember(source) { projectCommentContent(source) }
    var mediaActionTarget by remember(source) { mutableStateOf<RemoteMediaTarget?>(null) }
    mediaActionTarget?.let { target ->
        RemoteMediaActionsSheet(
            target = target,
            onDismiss = { mediaActionTarget = null },
        )
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        if (projection.displayText.isNotBlank()) {
            MarkdownText(
                text = projection.displayText,
                color = color,
                highlight = highlight,
                // ISSUE235: only the text; the media keep their own long press.
                selectable = selectable,
            )
        }
        projection.media.forEach { media ->
            RemoteCommentMediaPreview(
                media = media,
                onImageClick = { onMediaClick(media) },
                onLongClick = { mediaActionTarget = media.actionTarget() },
            )
        }
    }
}

@Composable
internal fun RemoteCommentMediaPreviews(
    source: String,
    modifier: Modifier = Modifier,
    onMediaClick: (RemoteCommentMedia) -> Unit = {},
) {
    val media = remember(source) { projectCommentContent(source).media }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        media.forEach { item ->
            RemoteCommentMediaPreview(
                media = item,
                onImageClick = { onMediaClick(item) },
            )
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun RemoteCommentMediaPreview(
    media: RemoteCommentMedia,
    onImageClick: () -> Unit,
    // ISSUE310B_NO_LONG_PRESS_WITHOUT_ACTIONS_V1 (review 2026-11-21): profile previews have
    // no media actions; TalkBack must not offer a long press that does nothing.
    onLongClick: (() -> Unit)? = null,
) {
    val policy = LocalCommentMediaPolicy.current
    val mediaActionsLabel = onLongClick?.let { stringResource(R.string.comp_media_actions) }
    // One picture at a time: a tap loads this one, and it stays loaded while the
    // comment is on screen or comes back to it.
    var loadRequested by rememberSaveable(media.uri) { mutableStateOf(false) }
    if (!policy.loadAutomatically && !loadRequested) {
        CommentMediaPlaceholder(
            kind = media.kind,
            onLoad = { loadRequested = true },
            onLongClick = onLongClick,
        )
        return
    }
    val baseModifier = Modifier
        .fillMaxWidth()
        .clip(MaterialTheme.shapes.medium)
    when (media.kind) {
        RemoteCommentMediaKind.IMAGE -> RemoteImage(
            uri = media.uri,
            label = stringResource(R.string.comp_comment_image),
            modifier = baseModifier.combinedClickable(
                onClickLabel = stringResource(R.string.comp_open_comment_image_fullscreen),
                onLongClickLabel = onLongClick?.let { stringResource(R.string.all_media_actions) },
                onLongClick = onLongClick,
                onClick = onImageClick,
            ).testTag(COMMENT_PICTURE_TEST_TAG),
            contentScale = ContentScale.Fit,
            adaptToSourceAspectRatio = true,
        )
        RemoteCommentMediaKind.GIF -> if (policy.gifsPlay) {
            RemoteGifMedia(
                uri = media.uri,
                label = stringResource(R.string.comp_comment_gif),
                playing = true,
                modifier = baseModifier
                    .then(
                        if (onLongClick != null && mediaActionsLabel != null) {
                            Modifier.longPressOnly(label = mediaActionsLabel, onLongPress = onLongClick)
                        } else {
                            Modifier
                        },
                    )
                    .testTag(COMMENT_GIF_TEST_TAG),
                contentScale = ContentScale.Fit,
                adaptToSourceAspectRatio = true,
            )
        } else {
            // A GIF does not play by itself where a video would not autoplay; a
            // tap plays and pauses it (a GIF the reader tapped to load plays).
            var playing by rememberSaveable(media.uri) { mutableStateOf(loadRequested) }
            RemoteGifMedia(
                uri = media.uri,
                label = stringResource(R.string.comp_comment_gif),
                playing = playing,
                modifier = baseModifier
                    .combinedClickable(
                        role = Role.Button,
                        onClickLabel = stringResource(if (playing) R.string.comp_gif_pause else R.string.comp_gif_play),
                        onLongClickLabel = mediaActionsLabel,
                        onLongClick = onLongClick,
                        onClick = { playing = !playing },
                    )
                    .testTag(COMMENT_GIF_TEST_TAG),
                contentScale = ContentScale.Fit,
                adaptToSourceAspectRatio = true,
                overlay = {
                    if (!playing) {
                        Surface(
                            modifier = Modifier.align(Alignment.Center),
                            shape = MaterialTheme.shapes.extraLarge,
                            color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f),
                            contentColor = Color.White,
                        ) {
                            Icon(
                                imageVector = Symbols.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.padding(8.dp).size(28.dp),
                            )
                        }
                    }
                },
            )
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun CommentMediaPlaceholder(
    kind: RemoteCommentMediaKind,
    onLoad: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val text = stringResource(
        when (kind) {
            RemoteCommentMediaKind.IMAGE -> R.string.comp_comment_picture_tap_to_load
            RemoteCommentMediaKind.GIF -> R.string.comp_comment_gif_tap_to_load
        },
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.comp_load_comment_picture),
                onLongClickLabel = onLongClick?.let { stringResource(R.string.comp_media_actions) },
                onLongClick = onLongClick,
                onClick = onLoad,
            )
            .testTag(COMMENT_MEDIA_PLACEHOLDER_TEST_TAG),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = when (kind) {
                    RemoteCommentMediaKind.IMAGE -> Symbols.Image
                    RemoteCommentMediaKind.GIF -> Symbols.GifBox
                },
                contentDescription = null,
            )
            Text(text = text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * Long press only: a plain tap is left unconsumed, so it still reaches the
 * comment body around the media (tap-to-collapse). Uses the platform
 * long-press timeout; exposed to accessibility as a long-click action.
 *
 * ISSUE51_SCROLL_IS_NOT_A_LONG_PRESS_V1: waitForUpOrCancellation() also
 * returns null when the list takes the pointer for a scroll; only the
 * timeout running out is a long press (a scroll used to open the sheet and
 * stall the list).
 */
internal fun Modifier.longPressOnly(label: String, onLongPress: () -> Unit): Modifier =
    semantics {
        onLongClick(label = label) {
            onLongPress()
            true
        }
    }.pointerInput(onLongPress) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            val endedBeforeTimeout = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                waitForUpOrCancellation()
                true
            }
            if (endedBeforeTimeout == null) {
                onLongPress()
                // Swallow the rest of this gesture so the lift is not a tap.
                do {
                    val event = awaitPointerEvent()
                    event.changes.forEach { change -> change.consume() }
                } while (event.changes.any { change -> change.pressed })
            }
        }
    }
