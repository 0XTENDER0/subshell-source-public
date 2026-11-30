package io.github.brealorg.subshell.ui.screens

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.communityposts.CommunityActivityEntry
import io.github.brealorg.subshell.communityposts.CommunityActivityStore
import io.github.brealorg.subshell.communityposts.CommunityPostNotificationCenter
import io.github.brealorg.subshell.communityposts.CommunityStream
import io.github.brealorg.subshell.inbox.CommunityActivityGroup
import io.github.brealorg.subshell.inbox.CommunityActivityRules
import io.github.brealorg.subshell.inbox.communityActivityGroups
import io.github.brealorg.subshell.inbox.isRead
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.components.CommunityAvatar
import io.github.brealorg.subshell.ui.normalizedPostIdentity
import io.github.brealorg.subshell.ui.shortAge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ISSUE322_ACTIVITY_LISTS_WHAT_WATCHED_COMMUNITIES_BROUGHT_V1: the active signed-in
 * account's rows from what its watched communities brought, read again whenever the
 * store changes in this process or the app comes back (a check may have run).
 */
@Composable
internal fun rememberCommunityActivityGroups(state: SubshellState): List<CommunityActivityGroup> {
    val context = LocalContext.current.applicationContext
    val account = state.activeAccountId
    val authenticated = state.activeAccountIsAuthenticated
    val storeRevision by CommunityActivityStore.revision.collectAsStateWithLifecycle()
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes += 1 }
    var entries by remember(account) { mutableStateOf(emptyList<CommunityActivityEntry>()) }
    LaunchedEffect(account, authenticated, storeRevision, resumes) {
        entries = if (!authenticated) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) {
                runCatching { CommunityActivityStore(context).entries(account, System.currentTimeMillis()) }
                    .getOrDefault(emptyList())
            }
        }
    }
    val readPostIds = state.readPostIds.mapTo(hashSetOf(), ::normalizedPostIdentity)
    val rules = CommunityActivityRules(
        showNsfw = state.showNsfwPosts,
        isCommunityMuted = { name -> state.isCommunityMuted(name) },
        isCommunityHidden = state::isCommunityHidden,
        readPostIds = readPostIds,
    )
    return communityActivityGroups(entries, rules)
}

/** Marks [entries] read for [accountStableId] and takes their notifications away. */
internal suspend fun markCommunityActivityRead(
    context: Context,
    accountStableId: String,
    entries: List<CommunityActivityEntry>,
) {
    if (entries.isEmpty()) return
    withContext(Dispatchers.IO) {
        runCatching {
            CommunityActivityStore(context.applicationContext)
                .markRead(accountStableId, entries.map { it.thingId }, System.currentTimeMillis())
        }
        entries.forEach { entry -> CommunityPostNotificationCenter.cancelEntry(context, accountStableId, entry) }
    }
}

@Composable
internal fun communityActivityTitle(group: CommunityActivityGroup, communityLabel: String): String =
    when (group.stream) {
        CommunityStream.POSTS -> pluralStringResource(R.plurals.activity_community_new_posts, group.entries.size, group.entries.size, communityLabel)
        CommunityStream.COMMENTS -> pluralStringResource(R.plurals.activity_community_new_comments, group.entries.size, group.entries.size, communityLabel)
    }

/** What a row or a sheet line says about one entry: the notification's rules (no NSFW title). */
@Composable
internal fun communityActivityEntryText(entry: CommunityActivityEntry): String = when (entry.stream) {
    CommunityStream.POSTS -> when {
        entry.nsfw -> stringResource(R.string.notif_community_nsfw_post_title_hidden)
        entry.title.isBlank() -> stringResource(R.string.notif_community_post_without_title)
        else -> entry.title
    }
    CommunityStream.COMMENTS -> when {
        entry.nsfw -> stringResource(R.string.notif_community_nsfw_comment_text_hidden)
        else -> stringResource(R.string.notif_community_comment_by_on, "u/${entry.author}", entry.title, entry.excerpt.orEmpty())
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CommunityActivityRow(
    state: SubshellState,
    group: CommunityActivityGroup,
    read: Boolean,
    age: String,
    selectionMode: Boolean,
    selected: Boolean,
    onToggleSelected: () -> Unit,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
) {
    val readStateLabel = stringResource(if (read) R.string.scr_inbox_read else R.string.scr_inbox_unread)
    val hapticFeedback = LocalHapticFeedback.current
    val selectLabel = stringResource(R.string.scr_select_activity)
    val community = state.communityFor(group.community)
    val label = state.subredditLabel(group.community)
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = when {
            selectionMode && selected -> MaterialTheme.colorScheme.surfaceContainerHigh
            !read -> MaterialTheme.colorScheme.surfaceContainer
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        ListItem(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    stateDescription = readStateLabel
                    if (selectionMode) this.selected = selected
                }
                .combinedClickable(
                    onClick = { if (selectionMode) onToggleSelected() else onOpen() },
                    onLongClickLabel = selectLabel,
                    onLongClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (selectionMode) onToggleSelected() else onLongPress()
                    },
                ),
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                if (selectionMode) {
                    Checkbox(checked = selected, onCheckedChange = { onToggleSelected() })
                } else {
                    Box(modifier = Modifier.size(48.dp)) {
                        if (!read) {
                            Surface(
                                modifier = Modifier.align(Alignment.CenterStart).size(6.dp),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                            ) {}
                        }
                        CommunityAvatar(
                            name = group.community,
                            accent = Color(community?.accent ?: DEFAULT_ACTIVITY_ACCENT),
                            iconImageUri = community?.iconImageUri,
                            modifier = Modifier.align(Alignment.CenterEnd).size(40.dp),
                        )
                    }
                }
            },
            content = {
                Text(
                    communityActivityTitle(group, label),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (read) FontWeight.Normal else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            supportingContent = {
                Text(
                    group.entries.take(3).map { communityActivityEntryText(it) }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingContent = {
                Text(shortAge(age), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            },
        )
    }
}

/**
 * A row with several posts (or comments) opens this list, newest first; a tap opens one
 * and marks it read.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunityActivityGroupSheet(
    state: SubshellState,
    group: CommunityActivityGroup,
    onOpen: (CommunityActivityEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val readPostIds = state.readPostIds.mapTo(hashSetOf(), ::normalizedPostIdentity)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                communityActivityTitle(group, state.subredditLabel(group.community)),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            LazyColumn {
                items(group.entries, key = { it.thingId }) { entry ->
                    val read = entry.isRead(readPostIds)
                    val readLabel = stringResource(if (read) R.string.scr_inbox_read else R.string.scr_inbox_unread)
                    ListItem(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { stateDescription = readLabel }
                            .combinedClickable(onClick = { onOpen(entry) }),
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        content = {
                            Text(
                                communityActivityEntryText(entry),
                                fontWeight = if (read) FontWeight.Normal else FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        supportingContent = { Text("u/${entry.author}", maxLines = 1) },
                    )
                }
            }
        }
    }
}

private const val DEFAULT_ACTIVITY_ACCENT = 0xFF6750A4L
