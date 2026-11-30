package io.github.brealorg.subshell.ui.screens

import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Badge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.ui.ContentFilterDraftError
import io.github.brealorg.subshell.ui.ContentFilterType
import io.github.brealorg.subshell.ui.ContentFilters
import io.github.brealorg.subshell.ui.ScreenMargin
import io.github.brealorg.subshell.ui.app.predictiveBackPage
import io.github.brealorg.subshell.ui.app.rememberPredictiveBackPage
import io.github.brealorg.subshell.ui.components.RouteTopBar
import io.github.brealorg.subshell.ui.components.SettingsListItem
import io.github.brealorg.subshell.ui.components.rememberRouteTopBarScrollBehavior
import io.github.brealorg.subshell.ui.components.settingsRowBleed
import io.github.brealorg.subshell.ui.contentFilterDraftError
import io.github.brealorg.subshell.ui.contentFilterInputWithoutControlCharacters
import io.github.brealorg.subshell.ui.contentFilterSummary
import io.github.brealorg.subshell.ui.symbols.Symbols

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentFiltersScreen(
    filters: ContentFilters,
    onAdd: (ContentFilterType, String, String?) -> Unit,
    onRemove: (ContentFilterType, String, String?) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    // ISSUE318: the topic filter, beside the types; null leaves it out.
    topicActions: TopicFilterActions? = null,
    joinedCommunities: Set<String> = emptySet(),
    showNsfw: Boolean = false,
    // SETTINGSMAP02_FILTER_CHOICES_ARE_ON_THE_FILTERS_PAGE_V1: rows Settings owns (Languages
    // after the filter types; how filters behave under their own heading).
    moreFilterRows: (LazyListScope.() -> Unit)? = null,
    behaviourRows: (LazyListScope.() -> Unit)? = null,
) {
    var selectedType by rememberSaveable { mutableStateOf<ContentFilterType?>(null) }
    var topicsVisible by rememberSaveable { mutableStateOf(false) }
    var activeFiltersVisible by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    // CONTENTFILTER03_COMMUNITY_SCOPED_FILTERS_V1
    var draftCommunity by rememberSaveable { mutableStateOf("") }

    fun navigateUp() {
        when {
            activeFiltersVisible -> activeFiltersVisible = false
            topicsVisible -> topicsVisible = false
            selectedType != null -> {
                selectedType = null
                draft = ""
                draftCommunity = ""
            }
            else -> onBack()
        }
    }

    // ISSUE249_IN_SCREEN_PAGES_FOLLOW_THE_BACK_GESTURE_V1: a filter list or
    // type follows the back gesture back to the level above.
    val pageBack = rememberPredictiveBackPage(
        enabled = activeFiltersVisible || topicsVisible || selectedType != null,
        onBack = ::navigateUp,
    )

    val routeTopBarScroll = rememberRouteTopBarScrollBehavior()
    Column(
        modifier
            .predictiveBackPage(pageBack)
            .fillMaxSize()
            .nestedScroll(routeTopBarScroll.nestedScrollConnection),
    ) {
        RouteTopBar(
            title = {
                Text(
                    when {
                        activeFiltersVisible -> stringResource(R.string.all_active_filters)
                        topicsVisible -> stringResource(R.string.topic_filter_title)
                        selectedType != null -> selectedType?.let { stringResource(it.labelRes) }.orEmpty()
                        else -> stringResource(R.string.all_content_filters)
                    },
                )
            },
            navigationIcon = {
                IconButton(onClick = ::navigateUp) {
                    Icon(Symbols.ArrowBack, contentDescription = stringResource(R.string.scr_back))
                }
            },
            scrollBehavior = routeTopBarScroll,
        )

        when {
            activeFiltersVisible -> ActiveFiltersContent(
                filters = filters,
                onRemove = onRemove,
                onRemoveTopic = topicActions?.onRemove,
            )

            topicsVisible && topicActions != null -> TopicFilterEditor(
                filters = filters,
                joined = joinedCommunities,
                actions = topicActions,
                showNsfw = showNsfw,
            )

            selectedType != null -> ContentFilterEditor(
                type = checkNotNull(selectedType),
                filters = filters,
                draft = draft,
                onDraftChange = { draft = it },
                draftCommunity = draftCommunity,
                onDraftCommunityChange = { draftCommunity = it },
                onAdd = onAdd,
                onRemove = onRemove,
            )

            else -> ContentFilterOverview(
                filters = filters,
                moreFilterRows = moreFilterRows,
                behaviourRows = behaviourRows,
                onOpenActiveFilters = { activeFiltersVisible = true },
                onOpenTopics = topicActions?.let { { topicsVisible = true } },
                onOpenType = { type ->
                    selectedType = type
                    draft = ""
                    draftCommunity = ""
                },
            )
        }
    }
}

@Composable
private fun ContentFilterOverview(
    filters: ContentFilters,
    onOpenActiveFilters: () -> Unit,
    onOpenType: (ContentFilterType) -> Unit,
    onOpenTopics: (() -> Unit)? = null,
    moreFilterRows: (LazyListScope.() -> Unit)? = null,
    behaviourRows: (LazyListScope.() -> Unit)? = null,
) {
    val hasActiveFilters = filters.size > 0

    LazyColumn(
        contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, bottom = 32.dp),
    ) {
        item("summary") {
            Surface(
                onClick = onOpenActiveFilters,
                enabled = hasActiveFilters,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                shape = MaterialTheme.shapes.medium,
                color = if (hasActiveFilters) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                contentColor = if (hasActiveFilters) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Symbols.FilterAlt, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            contentFilterSummary(filters).asString(),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            // LOWUX3_FILTER_OVERVIEW_NAMES_EVERY_PLACE_V1 (OCB-191)
                            stringResource(R.string.all2_matching_posts_are_hidden_from_your_feeds),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (hasActiveFilters) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    if (hasActiveFilters) {
                        Spacer(Modifier.width(10.dp))
                        Icon(
                            Symbols.ArrowForward,
                            contentDescription = stringResource(R.string.scr_show_all_active_filters),
                        )
                    }
                }
            }
        }

        item("filter-by") {
            // CONTENTFILTERLOOK01_THE_PAGE_LOOKS_LIKE_SETTINGS_V1: the same headings and row icons
            // as the other settings pages.
            ContentFilterSectionTitle(stringResource(R.string.all_filter_by))
        }

        items(
            items = ContentFilterType.entries,
            key = ContentFilterType::name,
        ) { type ->
            ContentFilterTypeRow(
                type = type,
                activeCount = filterEntryViews(filters, type).size,
                onClick = { onOpenType(type) },
            )
        }
        // ISSUE318_A_COMMUNITY_IS_HIDDEN_BY_WHAT_IT_SAYS_IT_IS_V1
        if (onOpenTopics != null) {
            item("topics") {
                FilterRow(
                    title = stringResource(R.string.topic_filter_title),
                    description = stringResource(R.string.topic_filter_row_description),
                    activeCount = filters.topics.size,
                    onClick = onOpenTopics,
                    icon = Symbols.Explore,
                )
            }
        }
        moreFilterRows?.invoke(this)
        if (behaviourRows != null) {
            item("behaviour") {
                ContentFilterSectionTitle(stringResource(R.string.all_behaviour))
            }
            behaviourRows()
        }
    }
}

@Composable
private fun ContentFilterTypeRow(
    type: ContentFilterType,
    activeCount: Int,
    onClick: () -> Unit,
) = FilterRow(stringResource(type.labelRes), stringResource(type.descriptionRes), activeCount, onClick, type.icon)

private val ContentFilterType.icon: ImageVector
    get() = when (this) {
        ContentFilterType.WORD -> Symbols.TextFormat
        ContentFilterType.COMMUNITY -> Symbols.Groups
        ContentFilterType.USER -> Symbols.Person
        ContentFilterType.DOMAIN -> Symbols.Link
        ContentFilterType.FLAIR -> Symbols.Label
    }

@Composable
private fun FilterRow(
    title: String,
    description: String,
    activeCount: Int,
    onClick: () -> Unit,
    icon: ImageVector? = null,
) {
    // M3225_SETTINGS_ROWS_ARE_LIST_ITEMS_V1
    SettingsListItem(
        title = title,
        description = description,
        icon = icon,
        modifier = Modifier
            .settingsRowBleed()
            .clickable(onClick = onClick),
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (activeCount > 0) {
                    Badge(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Text(activeCount.toString())
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Icon(Symbols.ArrowForward, contentDescription = null)
            }
        },
    )
}

@Composable
private fun ActiveFiltersContent(
    filters: ContentFilters,
    onRemove: (ContentFilterType, String, String?) -> Unit,
    onRemoveTopic: ((String) -> Unit)? = null,
) {
    val activeTypes = ContentFilterType.entries.filter { type ->
        filterEntryViews(filters, type).isNotEmpty()
    }

    LazyColumn(
        contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, bottom = 32.dp),
    ) {
        item("active-explanation") {
            Text(
                stringResource(R.string.all_every_local_filter_currently_hiding_posts_from),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }

        if (activeTypes.isEmpty() && filters.topics.isEmpty()) {
            item("active-empty") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(stringResource(R.string.scr_no_active_filters), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.all_nothing_is_currently_being_hidden_by_a),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        activeTypes.forEach { type ->
            val entries = filterEntryViews(filters, type)
            item("active-title-${type.name}") {
                ContentFilterSectionTitle("${stringResource(type.labelRes)} · ${entries.size}")
            }
            item("active-${type.name}") {
                ContentFilterEntryChips(entries) { entry -> onRemove(type, entry.value, entry.community) }
            }
        }
        // ISSUE318: topics count among the active filters, so they are listed too.
        if (filters.topics.isNotEmpty() && onRemoveTopic != null) {
            item("active-title-topics") {
                ContentFilterSectionTitle("${stringResource(R.string.topic_filter_title)} · ${filters.topics.size}")
            }
            item("active-topics") {
                ContentFilterEntryChips(filters.topics.sorted().map(::ContentFilterEntryView)) { entry ->
                    onRemoveTopic(entry.value)
                }
            }
        }
    }
}

@Composable
private fun ContentFilterEditor(
    type: ContentFilterType,
    filters: ContentFilters,
    draft: String,
    onDraftChange: (String) -> Unit,
    draftCommunity: String,
    onDraftCommunityChange: (String) -> Unit,
    onAdd: (ContentFilterType, String, String?) -> Unit,
    onRemove: (ContentFilterType, String, String?) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val entries = filterEntryViews(filters, type)
    var communityFieldVisible by rememberSaveable(type) { mutableStateOf(draftCommunity.isNotBlank()) }
    // CONTENTFILTER06_SCOPED_RULE_NEEDS_VALID_COMMUNITY_V1
    val draftError = contentFilterDraftError(type, draft, draftCommunity)

    fun addDraft() {
        if (draft.isBlank() || draftError != null) return
        onAdd(type, draft, draftCommunity.takeIf { type.scopable && it.isNotBlank() })
        onDraftChange("")
        focusManager.clearFocus()
    }

    LazyColumn(
        contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, bottom = 32.dp),
    ) {
        item("add") {
            OutlinedTextField(
                value = draft,
                onValueChange = { value -> onDraftChange(contentFilterInputWithoutControlCharacters(value)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.scr_add, stringResource(type.singularLabelRes))) },
                placeholder = { Text(stringResource(type.placeholderRes)) },
                isError = draftError == ContentFilterDraftError.VALUE,
                supportingText = {
                    Text(
                        if (draftError == ContentFilterDraftError.VALUE) {
                            contentFilterValueError(type)
                        } else {
                            stringResource(type.descriptionRes)
                        },
                    )
                },
                trailingIcon = {
                    IconButton(
                        enabled = draft.isNotBlank() && draftError == null,
                        onClick = ::addDraft,
                    ) {
                        Icon(Symbols.Add, contentDescription = stringResource(R.string.scr_add_filter))
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { addDraft() }),
            )
        }

        // CONTENTFILTER03_COMMUNITY_SCOPED_FILTERS_V1
        // CONTENTFILTERLOOK01_ONE_FIELD_AND_A_COMMUNITY_CHIP_V1: the community field shows once the
        // reader asks for it; turning the chip off clears it (the filter is then everywhere).
        if (type.scopable) {
            item("only-in-community") {
                FilterChip(
                    selected = communityFieldVisible,
                    onClick = {
                        if (communityFieldVisible) onDraftCommunityChange("")
                        communityFieldVisible = !communityFieldVisible
                    },
                    label = { Text(stringResource(R.string.content_filter_only_in_one_community)) },
                    leadingIcon = if (communityFieldVisible) {
                        { Icon(Symbols.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else {
                        { Icon(Symbols.Groups, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    },
                )
            }
        }
        if (type.scopable && communityFieldVisible) {
            item("add-community") {
                OutlinedTextField(
                    value = draftCommunity,
                    onValueChange = { value -> onDraftCommunityChange(contentFilterInputWithoutControlCharacters(value)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.scr_only_in_community_optional)) },
                    // CONTENTFILTERAUDIT01_FILTER_LABELS_ARE_IN_THE_APPS_LANGUAGE_V1
                    placeholder = { Text(stringResource(R.string.content_filter_community_placeholder)) },
                    isError = draftError == ContentFilterDraftError.COMMUNITY,
                    supportingText = {
                        Text(
                            if (draftError == ContentFilterDraftError.COMMUNITY) {
                                stringResource(R.string.scr_filter_error_community)
                            } else {
                                stringResource(R.string.all_leave_empty_to_filter_everywhere)
                            },
                        )
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { addDraft() }),
                )
            }
        }

        item("list-title") {
            ContentFilterSectionTitle(
                if (entries.isEmpty()) {
                    stringResource(
                        when (type) {
                            ContentFilterType.WORD -> R.string.filters_none_word
                            ContentFilterType.COMMUNITY -> R.string.filters_none_community
                            ContentFilterType.USER -> R.string.filters_none_user
                            ContentFilterType.DOMAIN -> R.string.filters_none_domain
                            ContentFilterType.FLAIR -> R.string.filters_none_flair
                        },
                    )
                } else {
                    "${stringResource(type.labelRes)} · ${entries.size}"
                },
            )
        }

        if (entries.isNotEmpty()) {
            item("entries") {
                ContentFilterEntryChips(entries) { entry -> onRemove(type, entry.value, entry.community) }
            }
        }
    }
}

/** A filter as the lists show it: everywhere, or only in one community. */
internal data class ContentFilterEntryView(
    val value: String,
    val community: String? = null,
) {
    val key: String get() = community?.let { "$it\t$value" } ?: value

    /**
     * CONTENTFILTERAUDIT01_FILTER_LABELS_ARE_IN_THE_APPS_LANGUAGE_V1: TalkBack read
     * "Fjern spoiler in r/movies"; the community part is a resource now.
     */
    @Composable
    fun spokenLabel(): String =
        community?.let { stringResource(R.string.content_filter_entry_in_community, value, it) } ?: value
}

internal fun filterEntryViews(filters: ContentFilters, type: ContentFilterType): List<ContentFilterEntryView> =
    filters.entries(type).sorted().map { value -> ContentFilterEntryView(value) } +
        filters.scopedEntries(type).map { rule -> ContentFilterEntryView(rule.value, rule.community) }


/** What a refused value needs, by filter type (OCB-192). */
@Composable
private fun contentFilterValueError(type: ContentFilterType): String = when (type) {
    ContentFilterType.COMMUNITY -> stringResource(R.string.scr_filter_error_community)
    ContentFilterType.USER -> stringResource(R.string.scr_filter_error_user)
    ContentFilterType.DOMAIN -> stringResource(R.string.scr_filter_error_domain)
    ContentFilterType.FLAIR -> stringResource(R.string.scr_filter_error_flair)
    ContentFilterType.WORD -> stringResource(R.string.scr_filter_error_word)
}
