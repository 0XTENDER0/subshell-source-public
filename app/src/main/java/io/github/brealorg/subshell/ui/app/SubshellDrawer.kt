package io.github.brealorg.subshell.ui.app

import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.selected
import io.github.brealorg.subshell.ui.components.OneLineAutoSizeLabel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Badge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.data.account.CustomFeedsUiState
import io.github.brealorg.subshell.data.account.RedditSubscriptionsUiState
import io.github.brealorg.subshell.model.Community
import io.github.brealorg.subshell.ui.DrawerCommunitiesMode
import io.github.brealorg.subshell.ui.DrawerDynamicGroup
import io.github.brealorg.subshell.ui.DrawerDynamicGroupExpansion
import io.github.brealorg.subshell.ui.FeedSource
import io.github.brealorg.subshell.ui.MainDestination
import io.github.brealorg.subshell.ui.RECENT_COMMUNITY_DRAWER_LIMIT
import io.github.brealorg.subshell.ui.SecondaryDestination
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.components.CommunityAvatar
import io.github.brealorg.subshell.ui.components.ScrollPositionIndicator
import io.github.brealorg.subshell.ui.components.SubshellWordmark
import io.github.brealorg.subshell.ui.ThemeChoice
import io.github.brealorg.subshell.ui.drawerThemeChoices
import io.github.brealorg.subshell.ui.components.PostLayoutDropdown
import io.github.brealorg.subshell.ui.components.postLayoutIcon
import io.github.brealorg.subshell.ui.symbols.Symbols
import io.github.brealorg.subshell.ui.toggleDrawerDynamicGroup
import kotlinx.coroutines.delay

@Composable
internal fun SubshellDrawer(
    state: SubshellState,
    redditFeed: FeedEntryPoints,
    customFeeds: CustomFeedsEntryPoints,
    activeCustomFeedPath: String?,
    onSelectFeedSource: (FeedSource) -> Unit,
    onOpenCustomFeed: (String) -> Unit,
    onOpenMutedCommunities: () -> Unit,
    onEditCommunityMute: (String) -> Unit,
    // ISSUE211/ISSUE319: two rows with the setting, the NSFW one while NSFW posts show.
    randomCommunityAction: RandomCommunityAction? = null,
    // NAVAUDIT01_THE_RANDOM_POOL_FILLS_WHILE_THE_MENU_SHOWS_V1: the drawer's content is
    // composed while closed too; Reddit is asked only once the menu opens.
    drawerOpen: Boolean = true,
    onAction: (() -> Unit) -> Unit,
) {
    val customFeedsState = customFeeds.customFeedsState
    val onLoadCustomFeeds = customFeeds.onLoadCustomFeeds
    val redditSubscriptionsState = redditFeed.redditSubscriptionsState
    // SUBS01C2_SINGLE_COMMUNITIES_OWNER_AND_SCROLL_AFFORDANCE_V1
    var communitiesExpanded by rememberSaveable(state.activeAccountId) {
        mutableStateOf(false)
    }
    var customFeedsExpanded by rememberSaveable(state.activeAccountId) {
        mutableStateOf(false)
    }
    val drawerListState = rememberLazyListState()
    val authenticatedCommunities = redditSubscriptionsState
        .takeIf { subscriptions -> subscriptions.matches(state.activeAccountId) }
        ?.communities
        .orEmpty()
    val joinedCommunities = if (state.activeAccountIsAuthenticated) {
        authenticatedCommunities
    } else {
        state.communities.filter { community -> community.id in state.joinedCommunityIds }
    }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { community -> community.name })

    val drawerCustomFeeds = if (state.activeAccountIsAuthenticated) {
        customFeedsState
            .takeIf { feeds ->
                feeds.accountStableId.isBlank() ||
                    feeds.accountStableId == state.activeAccountId
            }
            ?.feeds
            .orEmpty()
    } else {
        emptyList()
    }

    val activeCommunityMutes = state.activeCommunityMuteEntries()

    LaunchedEffect(state.activeAccountId, state.activeAccountIsAuthenticated) {
        if (state.activeAccountIsAuthenticated) {
            onLoadCustomFeeds(state.activeAccountId, false)
        }
    }

    LaunchedEffect(communitiesExpanded, state.drawerCommunitiesMode) {
        if (state.drawerCommunitiesMode == DrawerCommunitiesMode.COLLAPSIBLE &&
            communitiesExpanded
        ) {
            delay(60L)
            val headerIndex = drawerListState.layoutInfo.visibleItemsInfo
                .firstOrNull { item -> item.key == "drawer-communities-header" }
                ?.index
            if (headerIndex != null) {
                if (state.motionReduced) {
                    drawerListState.scrollToItem(headerIndex)
                } else {
                    drawerListState.animateScrollToItem(headerIndex)
                }
            }
        }
    }

    LaunchedEffect(customFeedsExpanded) {
        if (customFeedsExpanded) {
            delay(60L)
            val headerIndex = drawerListState.layoutInfo.visibleItemsInfo
                .firstOrNull { item -> item.key == "drawer-custom-feeds-header" }
                ?.index
            if (headerIndex != null) {
                if (state.motionReduced) {
                    drawerListState.scrollToItem(headerIndex)
                } else {
                    drawerListState.animateScrollToItem(headerIndex)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .padding(horizontal = 10.dp),
    ) {
        SubshellWordmark(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 14.dp),
            subtitle = stringResource(R.string.drawer_tagline),
        )

        // M3223_DRAWER_ROWS_ARE_MATERIAL_DRAWER_ITEMS_V1: the drawer uses the app's
        // one scroll indicator (#205, the reader's setting) instead of its own.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            LazyColumn(
                state = drawerListState,
                modifier = Modifier.fillMaxSize(),
            ) {
                item("drawer-feeds-title") {
                    DrawerSectionLabel(stringResource(R.string.drawer_section_feeds))
                }
                items(
                    items = listOf(
                        Triple(FeedSource.HOME, Symbols.Home, R.string.nav_home),
                        Triple(FeedSource.POPULAR, Symbols.TrendingUp, R.string.feed_popular),
                        Triple(FeedSource.ALL, Symbols.Public, R.string.feed_all),
                    ),
                    key = { (source, _, _) -> "drawer-feed-${source.name}" },
                ) { (source, icon, label) ->
                    CompactDrawerItem(
                        label = stringResource(label),
                        icon = icon,
                        selected = activeCustomFeedPath == null &&
                            state.destination == MainDestination.HOME &&
                            state.feedSource == source,
                        onClick = {
                            onAction {
                                onSelectFeedSource(source)
                            }
                        },
                    )
                }

                if (drawerCustomFeeds.isNotEmpty()) {
                    item("drawer-custom-feeds-header") {
                        CompactDrawerItem(
                            label = stringResource(R.string.drawer_custom_feeds_count, drawerCustomFeeds.size),
                            icon = Symbols.ViewList,
                            // LOWUX3_CUSTOM_FEEDS_HEADER_SELECTED_ONLY_ON_HOME_V1 (OCB-123):
                            // a remembered feed kept it lit next to Inbox or Profile.
                            selected = activeCustomFeedPath != null &&
                                state.destination == MainDestination.HOME && !customFeedsExpanded,
                            onClick = {
                                val next = toggleDrawerDynamicGroup(
                                    current = DrawerDynamicGroupExpansion(
                                        communitiesExpanded = communitiesExpanded,
                                        customFeedsExpanded = customFeedsExpanded,
                                    ),
                                    group = DrawerDynamicGroup.CUSTOM_FEEDS,
                                )
                                communitiesExpanded = next.communitiesExpanded
                                customFeedsExpanded = next.customFeedsExpanded
                            },
                            trailing = {
                                Icon(
                                    imageVector = if (customFeedsExpanded) {
                                        Symbols.KeyboardArrowDown
                                    } else {
                                        Symbols.KeyboardArrowRight
                                    },
                                    contentDescription = if (customFeedsExpanded) {
                                        stringResource(R.string.all_collapse_custom_feeds)
                                    } else {
                                        stringResource(R.string.all_expand_custom_feeds)
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                        )
                    }
                    if (customFeedsExpanded) {
                        items(
                            items = drawerCustomFeeds,
                            key = { feed -> "drawer-custom-feed-${feed.path}" },
                        ) { feed ->
                            CompactDrawerItem(
                                modifier = Modifier.padding(start = 20.dp),
                                label = feed.displayName.ifBlank {
                                    feed.path.substringAfterLast('/')
                                },
                                icon = Symbols.ViewList,
                                selected = state.destination == MainDestination.HOME &&
                                    activeCustomFeedPath == feed.path,
                                onClick = {
                                    onAction {
                                        onOpenCustomFeed(feed.path)
                                    }
                                },
                            )
                        }
                    }
                }

                item("drawer-communities-divider") {
                    DrawerSectionDivider()
                }

                when (state.drawerCommunitiesMode) {
                    DrawerCommunitiesMode.CURRENT -> {
                        item("drawer-communities-current") {
                            CompactDrawerItem(
                                label = stringResource(R.string.drawer_communities),
                                icon = Symbols.Groups,
                                selected = state.destination == MainDestination.SUBS &&
                                    state.secondaryDestination == null &&
                                    state.selectedSubreddit == null,
                                onClick = { onAction { state.navigate(MainDestination.SUBS) } },
                            )
                        }
                    }
                    DrawerCommunitiesMode.COLLAPSIBLE -> {
                        item("drawer-communities-header") {
                            CompactDrawerItem(
                                label = stringResource(R.string.drawer_communities),
                                icon = Symbols.Groups,
                                selected = state.destination == MainDestination.SUBS &&
                                    state.secondaryDestination == null &&
                                    state.selectedSubreddit == null,
                                onClick = { onAction { state.navigate(MainDestination.SUBS) } },
                                trailing = {
                                    IconButton(
                                        onClick = {
                                            val next = toggleDrawerDynamicGroup(
                                                current = DrawerDynamicGroupExpansion(
                                                    communitiesExpanded = communitiesExpanded,
                                                    customFeedsExpanded = customFeedsExpanded,
                                                ),
                                                group = DrawerDynamicGroup.COMMUNITIES,
                                            )
                                            communitiesExpanded = next.communitiesExpanded
                                            customFeedsExpanded = next.customFeedsExpanded
                                        },
                                    ) {
                                        Icon(
                                            imageVector = if (communitiesExpanded) {
                                                Symbols.KeyboardArrowDown
                                            } else {
                                                Symbols.KeyboardArrowRight
                                            },
                                            contentDescription = if (communitiesExpanded) {
                                                stringResource(R.string.all_collapse_communities)
                                            } else {
                                                stringResource(R.string.all_expand_communities)
                                            },
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                },
                            )
                        }
                        if (communitiesExpanded) {
                            drawerCommunityGroups(
                                state = state,
                                communities = joinedCommunities,
                                onAction = onAction,
                                onEditCommunityMute = onEditCommunityMute,
                            )
                        }
                    }
                    DrawerCommunitiesMode.FULL -> {
                        item("drawer-communities-header") {
                            CompactDrawerItem(
                                label = stringResource(R.string.drawer_communities),
                                icon = Symbols.Groups,
                                selected = state.destination == MainDestination.SUBS &&
                                    state.secondaryDestination == null &&
                                    state.selectedSubreddit == null,
                                onClick = { onAction { state.navigate(MainDestination.SUBS) } },
                            )
                        }
                        drawerCommunityGroups(
                            state = state,
                            communities = joinedCommunities,
                            onAction = onAction,
                            onEditCommunityMute = onEditCommunityMute,
                        )
                    }
                }

                item("drawer-you-divider") {
                    DrawerSectionDivider()
                }
                item("drawer-you-title") {
                    DrawerSectionLabel(stringResource(R.string.drawer_section_you))
                }
                item("drawer-you-inbox") {
                    CompactDrawerItem(
                        label = stringResource(R.string.drawer_inbox),
                        icon = Symbols.Inbox,
                        selected = state.destination == MainDestination.INBOX &&
                            state.secondaryDestination == null,
                        onClick = { onAction { state.navigate(MainDestination.INBOX) } },
                    )
                }
                item("drawer-you-profile") {
                    CompactDrawerItem(
                        label = stringResource(R.string.drawer_profile),
                        icon = Symbols.Person,
                        selected = state.destination == MainDestination.YOU &&
                            state.secondaryDestination == null,
                        onClick = { onAction { state.navigate(MainDestination.YOU) } },
                    )
                }
                // SEARCHBAR_HEADER_V1 (fork): what the top bar gave up lives here.
                if (state.searchBarHeader) {
                    item("drawer-switch-account") {
                        CompactDrawerItem(
                            label = "Switch account",
                            icon = Symbols.SwapHoriz,
                            selected = false,
                            isDestination = false,
                            onClick = { onAction { state.requestAccountSwitcher() } },
                        )
                    }
                    item("drawer-post-layout") {
                        var layoutMenuOpen by remember { mutableStateOf(false) }
                        Box {
                            CompactDrawerItem(
                                label = "Post layout · ${stringResource(state.postLayout.labelRes)}",
                                icon = postLayoutIcon(state.postLayout),
                                selected = false,
                                isDestination = false,
                                onClick = { layoutMenuOpen = true },
                            )
                            PostLayoutDropdown(
                                state = state,
                                expanded = layoutMenuOpen,
                                onDismiss = { layoutMenuOpen = false },
                            )
                        }
                    }
                }
                    }
            if (state.scrollPositionIndicator) {
                ScrollPositionIndicator(
                    state = drawerListState,
                    moreCanLoad = false,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }

        DrawerSectionDivider()

        if (activeCommunityMutes.isNotEmpty()) {
            CompactDrawerItem(
                label = stringResource(R.string.drawer_muted_communities),
                icon = Symbols.VolumeOff,
                selected = false,
                onClick = {
                    onAction { onOpenMutedCommunities() }
                },
                trailing = {
                    Badge {
                        Text(activeCommunityMutes.size.toString())
                    }
                },
            )
        }

        CompactDrawerItem(
            label = stringResource(R.string.drawer_show_nsfw),
            icon = if (state.showNsfwPosts) Symbols.Visibility else Symbols.VisibilityOff,
            selected = false,
            isDestination = false,
            onClick = { state.updateShowNsfwPosts(!state.showNsfwPosts) },
            // ISSUE75_NSFW_SWITCH_STATE_IS_ANNOUNCED_V1: the row was a plain
            // button to TalkBack; it is a switch with its on/off state.
            modifier = Modifier.semantics {
                role = Role.Switch
                toggleableState = ToggleableState(state.showNsfwPosts)
            },
            trailing = {
                Switch(
                    checked = state.showNsfwPosts,
                    onCheckedChange = null,
                )
            },
        )

        if (state.offersRandomCommunity(io.github.brealorg.subshell.ui.RandomCommunityPlacement.MENU) && randomCommunityAction != null) {
            val nsfw = state.offersRandomNsfwCommunity(io.github.brealorg.subshell.ui.RandomCommunityPlacement.MENU)
            androidx.compose.runtime.LaunchedEffect(randomCommunityAction, state.activeAccountId, nsfw, drawerOpen) {
                if (!drawerOpen) return@LaunchedEffect
                randomCommunityAction.prefill(io.github.brealorg.subshell.model.RandomCommunityKind.SFW)
                if (nsfw) randomCommunityAction.prefill(io.github.brealorg.subshell.model.RandomCommunityKind.NSFW)
            }
            CompactDrawerItem(
                label = stringResource(R.string.drawer_random_community),
                icon = Symbols.Shuffle,
                selected = false,
                isDestination = false,
                onClick = { onAction { randomCommunityAction.start(io.github.brealorg.subshell.model.RandomCommunityKind.SFW) } },
            )
            if (nsfw) {
                CompactDrawerItem(
                    label = stringResource(R.string.drawer_random_nsfw),
                    icon = Symbols.Shuffle,
                    selected = false,
                    isDestination = false,
                    onClick = { onAction { randomCommunityAction.start(io.github.brealorg.subshell.model.RandomCommunityKind.NSFW) } },
                )
            }
        }

        CompactDrawerItem(
            label = stringResource(R.string.drawer_settings),
            icon = Symbols.Settings,
            selected = state.secondaryDestination == SecondaryDestination.SETTINGS,
            onClick = { onAction { state.openSecondary(SecondaryDestination.SETTINGS) } },
        )

        DrawerThemeSelector(
            state = state,
            modifier = Modifier.padding(
                start = 12.dp,
                top = 4.dp,
                end = 12.dp,
                bottom = 10.dp,
            ),
        )
    }
}

@Composable
private fun CompactDrawerItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDestination: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    // ISSUE220_DRAWER_LABELS_WRAP_AT_LARGE_TEXT_V1: two lines before the
    // ellipsis ("Show NSFW …" at 200 % text).
    val labelText: @Composable () -> Unit = {
        Text(text = label, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    // M3223_DRAWER_ROWS_ARE_MATERIAL_DRAWER_ITEMS_V1 (#223, owner: Material
    // standard): every destination is a NavigationDrawerItem (56 dp, pill,
    // secondaryContainer when selected). LOWUI7_CHOICE_ROWS_SAY_WHICH_IS_SELECTED_V1
    // (OCB-124): the item is a tab with its selected state.
    if (isDestination) {
        NavigationDrawerItem(
            label = labelText,
            selected = selected,
            onClick = onClick,
            modifier = modifier,
            icon = { Icon(imageVector = icon, contentDescription = null) },
            badge = trailing,
        )
        return
    }
    // An action (a switch, a one-off command) keeps its own role, drawn like a
    // drawer item.
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null)
            // The same text style the destinations get from NavigationDrawerItem.
            Box(modifier = Modifier.weight(1f)) { labelText() }
            trailing?.invoke()
        }
    }
}


private fun androidx.compose.foundation.lazy.LazyListScope.drawerCommunityGroups(
    state: SubshellState,
    communities: List<Community>,
    onAction: (() -> Unit) -> Unit,
    onEditCommunityMute: (String) -> Unit,
) {
    val favorites = state.favoriteCommunities(communities)
        .filterNot { community -> state.isCommunityHidden(community.name) }
    val recent = if (state.drawerRecentCommunities) {
        state.recentCommunities(candidates = communities)
            .filterNot { community -> state.isCommunityFavorite(community.name) }
            .filterNot { community -> state.isCommunityHidden(community.name) }
            .take(RECENT_COMMUNITY_DRAWER_LIMIT)
    } else {
        emptyList()
    }
    val recentNames = recent
        .map { community -> community.name.lowercase() }
        .toSet()
    val otherCommunities = communities.filterNot { community ->
        state.isCommunityFavorite(community.name) ||
            state.isCommunityHidden(community.name) ||
            community.name.lowercase() in recentNames
    }

    if (favorites.isNotEmpty()) {
        item("drawer-favorite-communities-title") {
            DrawerCommunitySubsectionLabel(stringResource(R.string.all_favorites))
        }
        drawerCommunityItems(
            state = state,
            communities = favorites,
            onAction = onAction,
            onEditCommunityMute = onEditCommunityMute,
            keyPrefix = "drawer-favorite-community",
        )
    }

    if (recent.isNotEmpty()) {
        item("drawer-recent-communities-title") {
            DrawerCommunitySubsectionLabel(stringResource(R.string.all_recent))
        }
        drawerCommunityItems(
            state = state,
            communities = recent,
            onAction = onAction,
            onEditCommunityMute = onEditCommunityMute,
            keyPrefix = "drawer-recent-community",
        )
    }

    if (otherCommunities.isNotEmpty()) {
        if (favorites.isNotEmpty() || recent.isNotEmpty()) {
            item("drawer-other-communities-title") {
                DrawerCommunitySubsectionLabel(stringResource(R.string.all_other_communities))
            }
        }
        drawerCommunityItems(
            state = state,
            communities = otherCommunities,
            onAction = onAction,
            onEditCommunityMute = onEditCommunityMute,
        )
    }

    if (
        favorites.isEmpty() &&
        recent.isEmpty() &&
        otherCommunities.isEmpty() &&
        communities.isEmpty()
    ) {
        drawerCommunityItems(
            state = state,
            communities = emptyList(),
            onAction = onAction,
            onEditCommunityMute = onEditCommunityMute,
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.drawerCommunityItems(
    state: SubshellState,
    communities: List<Community>,
    onAction: (() -> Unit) -> Unit,
    onEditCommunityMute: (String) -> Unit,
    keyPrefix: String = "drawer-community",
) {
    if (communities.isEmpty()) {
        item("$keyPrefix-empty") {
            Text(
                text = stringResource(R.string.drawer_no_cached_communities),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 10.dp),
            )
        }
        return
    }

    items(
        items = communities,
        key = { community -> "$keyPrefix-${community.name.lowercase()}" },
    ) { community ->
        NavigationDrawerItem(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp),
            label = {
                Text(
                    text = stringResource(R.string.scr_r, community.name),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            selected = state.selectedSubreddit.equals(community.name, ignoreCase = true),
            icon = {
                CommunityAvatar(
                    name = community.name,
                    accent = Color(community.accent),
                    iconImageUri = community.iconImageUri,
                    modifier = Modifier.size(28.dp),
                )
            },
            badge = if (state.isCommunityMuted(community.name)) {
                {
                    IconButton(
                        // LOWUI7_TOUCH_TARGETS_ARE_48DP_V1 (OCB-301): the default
                        // IconButton keeps its 48dp target inside the 56dp row.
                        onClick = {
                            onAction { onEditCommunityMute(community.name) }
                        },
                    ) {
                        Icon(
                            imageVector = Symbols.VolumeOff,
                            contentDescription =
                                stringResource(R.string.drawer_mute_settings_for, community.name),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            } else {
                null
            },
            onClick = { onAction { state.openSubreddit(community.name) } },
        )
    }
}

@Composable
private fun DrawerCommunitySubsectionLabel(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = 28.dp,
            end = 16.dp,
            top = 5.dp,
            bottom = 1.dp,
        ),
    )
}

@Composable
private fun DrawerSectionLabel(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.titleSmall,
        // M3223_DRAWER_ROWS_ARE_MATERIAL_DRAWER_ITEMS_V1: Material's section
        // headline colour, not the accent.
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = 16.dp,
            end = 16.dp,
            top = 6.dp,
            bottom = 3.dp,
        ),
    )
}

@Composable
private fun DrawerSectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrawerThemeSelector(
    state: SubshellState,
    modifier: Modifier = Modifier,
) {
    val modes = drawerThemeChoices

    SingleChoiceSegmentedButtonRow(
        modifier = modifier.fillMaxWidth(),
    ) {
        modes.forEachIndexed { index, mode ->
            SegmentedButton(
                modifier = Modifier.weight(1f),
                selected = state.themeChoice == mode,
                onClick = { state.updateThemeChoice(mode) },
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = modes.size,
                ),
                icon = {},
                label = {
                    // ISSUE31_DRAWER_THEME_LABELS_ONE_LINE_V1: one line, shrinks instead of breaking.
                    OneLineAutoSizeLabel(
                        text = stringResource(mode.shortLabelRes),
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
            )
        }
    }
}
