package io.github.brealorg.subshell.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.topics.CommunityTopics
import io.github.brealorg.subshell.ui.ContentFilters
import io.github.brealorg.subshell.ui.ScreenMargin
import io.github.brealorg.subshell.ui.components.SettingsListItem
import io.github.brealorg.subshell.ui.components.settingsRowBleed
import io.github.brealorg.subshell.ui.contentFilterInputWithoutControlCharacters
import io.github.brealorg.subshell.ui.normalizeTopicFilterValue
import io.github.brealorg.subshell.ui.symbols.Symbols
import java.util.Locale

/** ISSUE318: what the topic editor can change. */
data class TopicFilterActions(
    val onAdd: (String) -> Unit,
    val onRemove: (String) -> Unit,
    val onKeepOut: (String) -> Unit,
    val onLetHide: (String) -> Unit,
)

/**
 * ISSUE318_A_TOPIC_SHOWS_WHAT_IT_WOULD_HIDE_V1 (#318): the reader's topics,
 * and below them every community seen in Popular and All that a topic names,
 * so a word that catches the wrong communities is seen before it hides them.
 * "Don't hide" keeps one community out of the filter for good; joined
 * communities are never hidden and say so.
 */
@Composable
internal fun TopicFilterEditor(
    filters: ContentFilters,
    joined: Set<String>,
    actions: TopicFilterActions,
    showNsfw: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    var draft by rememberSaveable { mutableStateOf("") }
    val revision = CommunityTopics.revision
    // Matches follow the topics on screen now, not only the ones saved.
    val matches = remember(filters.topics, revision, showNsfw) { topicMatches(filters.topics, showNsfw) }
    val draftMatches = remember(draft, revision, showNsfw) {
        normalizeTopicFilterValue(draft).takeIf(String::isNotEmpty)?.let { topicMatches(setOf(it), showNsfw) }.orEmpty()
    }
    fun add() {
        val value = normalizeTopicFilterValue(draft)
        if (value.isEmpty()) return
        actions.onAdd(value)
        draft = ""
        focusManager.clearFocus()
    }
    LazyColumn(contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, bottom = 32.dp)) {
        item("topic-explanation") {
            Text(
                stringResource(R.string.topic_filter_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        item("topic-add") {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = contentFilterInputWithoutControlCharacters(it) },
                label = { Text(stringResource(R.string.topic_filter_add_label)) },
                placeholder = { Text(stringResource(R.string.topic_filter_placeholder)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                trailingIcon = {
                    IconButton(onClick = ::add, enabled = normalizeTopicFilterValue(draft).isNotEmpty()) {
                        Icon(Symbols.Add, contentDescription = stringResource(R.string.topic_filter_add))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (draft.isNotBlank()) {
            item("topic-draft-preview") {
                Text(
                    if (draftMatches.isEmpty()) {
                        stringResource(R.string.topic_filter_draft_matches_none)
                    } else {
                        stringResource(
                            R.string.topic_filter_draft_matches,
                            draftMatches.take(DRAFT_PREVIEW_NAMES).joinToString(", ") { "r/${it.first}" } +
                                if (draftMatches.size > DRAFT_PREVIEW_NAMES) " …" else "",
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                )
            }
        }
        item("topic-list-title") {
            Text(
                if (filters.topics.isEmpty()) {
                    stringResource(R.string.topic_filter_no_topics)
                } else {
                    stringResource(R.string.topic_filter_topics_title, filters.topics.size)
                },
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
            )
        }
        items(filters.topics.sorted(), key = { "topic:$it" }) { topic ->
            SettingsListItem(
                title = topic,
                description = null,
                modifier = Modifier.settingsRowBleed(),
                trailing = {
                    IconButton(onClick = { actions.onRemove(topic) }) {
                        Icon(Symbols.Delete, contentDescription = stringResource(R.string.scr_remove, topic))
                    }
                },
            )
        }
        if (filters.topics.isNotEmpty()) {
            item("topic-matches-title") {
                Text(
                    stringResource(R.string.topic_filter_matches_title, matches.size),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                )
            }
            if (matches.isEmpty()) {
                item("topic-matches-empty") {
                    Text(
                        stringResource(R.string.topic_filter_matches_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(matches, key = { "match:${it.first}" }) { (community, topic) ->
                val isJoined = community in joined
                val kept = community in filters.topicExceptions
                SettingsListItem(
                    title = "r/$community",
                    description = when {
                        isJoined -> stringResource(R.string.topic_filter_match_joined, topic)
                        kept -> stringResource(R.string.topic_filter_match_kept, topic)
                        else -> stringResource(R.string.topic_filter_match_hidden, topic)
                    },
                    modifier = Modifier.settingsRowBleed(),
                    trailing = {
                        if (!isJoined) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = { if (kept) actions.onLetHide(community) else actions.onKeepOut(community) },
                                ) {
                                    Text(
                                        stringResource(
                                            if (kept) R.string.topic_filter_hide_it else R.string.topic_filter_dont_hide,
                                        ),
                                    )
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}

private const val DRAFT_PREVIEW_NAMES = 6

/**
 * CONTENTFILTERAUDIT01_THE_TOPIC_PREVIEW_RESPECTS_THE_NSFW_SETTING_V1: a community Reddit marks
 * NSFW is named here only while NSFW posts are shown.
 */
internal fun topicMatches(topics: Set<String>, showNsfw: Boolean): List<Pair<String, String>> {
    if (topics.isEmpty()) return emptyList()
    return CommunityTopics.knownEntries().mapNotNull { (name, entry) ->
        if (entry.over18 && !showNsfw) return@mapNotNull null
        io.github.brealorg.subshell.ui.communityTopicMatch(name, entry.text, topics)?.let { topic -> name to topic }
    }.sortedBy { it.first.lowercase(Locale.ROOT) }
}
