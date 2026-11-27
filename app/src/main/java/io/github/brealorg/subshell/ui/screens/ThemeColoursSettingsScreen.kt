package io.github.brealorg.subshell.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.ui.ScreenMargin
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.ThemeChoice
import io.github.brealorg.subshell.ui.VoteColorPalette
import io.github.brealorg.subshell.ui.components.RouteTopBar
import io.github.brealorg.subshell.ui.components.SegmentedChoiceRow
import io.github.brealorg.subshell.ui.components.SettingsListItem
import io.github.brealorg.subshell.ui.components.rememberRouteTopBarScrollBehavior
import io.github.brealorg.subshell.ui.components.settingsRowBleed
import io.github.brealorg.subshell.ui.symbols.Symbols
import io.github.brealorg.subshell.ui.theme.ThemeColour
import io.github.brealorg.subshell.ui.theme.ThemeContrast
import io.github.brealorg.subshell.ui.theme.ThemeStyle
import io.github.brealorg.subshell.ui.theme.isDarkScheme
import io.github.brealorg.subshell.ui.theme.systemContrastSupported

/**
 * ISSUE317_THEME_AND_COLOURS_IS_ITS_OWN_PAGE_V1 (#317, owner): Settings › Appearance ›
 * Theme & colours, after the Pixel's Wallpaper & style: the preview held on top, then
 * mode, colours (wallpaper or a basic colour), style (with a basic colour), contrast
 * (follows the system with wallpaper colours) and vote colours.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ThemeColoursSettingsScreen(
    state: SubshellState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val routeTopBarScroll = rememberRouteTopBarScrollBehavior()
    val wallpaperSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val wallpaperColours = state.dynamicColor && wallpaperSupported
    val palette = state.themePalette
    Column(modifier.fillMaxSize().nestedScroll(routeTopBarScroll.nestedScrollConnection)) {
        RouteTopBar(
            title = { Text(stringResource(R.string.settings_destination_theme_colours_title)) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Symbols.ArrowBack, contentDescription = stringResource(R.string.sw_back))
                }
            },
            scrollBehavior = routeTopBarScroll,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = ScreenMargin, top = 8.dp, end = ScreenMargin, bottom = 32.dp),
        ) {
            val preview: @Composable () -> Unit = {
                Surface(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.background) {
                    AppearanceSettingsPreview(
                        themeMode = state.themeMode,
                        dynamicColor = state.dynamicColor,
                        pureBlack = state.pureBlackDarkTheme,
                        palette = palette,
                        voteControlMode = state.voteControlMode,
                        voteColorPalette = state.voteColorPalette,
                        codeFont = state.codeFont,
                        reduceMotion = state.motionReduced,
                        modifier = Modifier.padding(bottom = 9.dp),
                    )
                }
            }
            // ISSUE32_APP_TEXT_SIZE_V1: at a larger text size the preview scrolls away.
            if (state.appTextScale.factor > 1f) {
                item(key = "theme-preview") { preview() }
            } else {
                stickyHeader(key = "theme-preview") { preview() }
            }

            item(key = "theme-mode") {
                ThemeSettingTitle(title = stringResource(R.string.theme_mode), description = null)
                SegmentedChoiceRow(
                    options = ThemeChoice.entries,
                    selected = state.themeChoice,
                    label = { choice -> stringResource(choice.shortLabelRes) },
                    onSelect = state::updateThemeChoice,
                    showSelectedIcon = false,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }

            item(key = "theme-colours") {
                ThemeSettingTitle(
                    title = stringResource(R.string.theme_colours),
                    description = stringResource(R.string.theme_colours_description),
                )
                ThemeColourSwatches(
                    wallpaperSupported = wallpaperSupported,
                    wallpaperSelected = wallpaperColours,
                    selected = palette.colour,
                    onWallpaper = { state.updateDynamicColor(true) },
                    onColour = { colour ->
                        state.updateThemePalette(palette.copy(colour = colour))
                        if (state.dynamicColor) state.updateDynamicColor(false)
                    },
                )
            }

            if (!wallpaperColours) {
                item(key = "theme-style") {
                    ThemeSettingTitle(
                        title = stringResource(R.string.theme_style),
                        description = stringResource(R.string.theme_style_description),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().selectableGroup().padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeStyle.entries.forEach { style ->
                            val selected = palette.style == style
                            FilterChip(
                                selected = selected,
                                onClick = { state.updateThemePalette(palette.copy(style = style)) },
                                label = { Text(stringResource(style.labelRes)) },
                                leadingIcon = if (selected) {
                                    { Icon(Symbols.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                } else {
                                    null
                                },
                                modifier = Modifier.semantics { this.role = Role.RadioButton },
                            )
                        }
                    }
                }
            }

            item(key = "theme-contrast") {
                ThemeSettingTitle(
                    title = stringResource(R.string.theme_contrast),
                    description = when {
                        wallpaperColours -> stringResource(R.string.theme_contrast_follows_wallpaper)
                        !systemContrastSupported() -> stringResource(R.string.theme_contrast_system_before_14)
                        else -> stringResource(R.string.theme_contrast_description)
                    },
                )
                SegmentedChoiceRow(
                    options = ThemeContrast.entries,
                    selected = if (wallpaperColours) ThemeContrast.SYSTEM else palette.contrast,
                    label = { contrast -> stringResource(contrast.labelRes) },
                    onSelect = { contrast -> state.updateThemePalette(palette.copy(contrast = contrast)) },
                    enabled = !wallpaperColours,
                    showSelectedIcon = false,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }

            item(key = "theme-vote-colours") {
                ThemeSettingTitle(
                    title = stringResource(R.string.set_vote_colours),
                    description = stringResource(R.string.set_theme_accent_or_red_upvotes_and_blue),
                )
                SegmentedChoiceRow(
                    options = VoteColorPalette.entries,
                    selected = state.voteColorPalette,
                    label = { choice -> stringResource(choice.labelRes) },
                    onSelect = state::updateVoteColorPalette,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ThemeSettingTitle(title: String, description: String?) {
    SettingsListItem(title = title, description = description, modifier = Modifier.settingsRowBleed())
}

/** The wallpaper swatch (Android 12+) and the nine basic colours, one radio group. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemeColourSwatches(
    wallpaperSupported: Boolean,
    wallpaperSelected: Boolean,
    selected: ThemeColour,
    onWallpaper: () -> Unit,
    onColour: (ThemeColour) -> Unit,
) {
    val context = LocalContext.current
    val dark = isDarkScheme()
    FlowRow(
        modifier = Modifier.fillMaxWidth().selectableGroup().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (wallpaperSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val wallpaperPrimary = if (dark) dynamicDarkColorScheme(context).primary else dynamicLightColorScheme(context).primary
            ColourSwatch(
                colour = wallpaperPrimary,
                label = stringResource(R.string.theme_colour_wallpaper),
                selected = wallpaperSelected,
                wallpaper = true,
                onClick = onWallpaper,
            )
        }
        ThemeColour.entries.forEach { colour ->
            ColourSwatch(
                colour = Color(colour.seed),
                label = stringResource(colour.labelRes),
                selected = !wallpaperSelected && selected == colour,
                wallpaper = false,
                onClick = { onColour(colour) },
            )
        }
    }
}

@Composable
private fun ColourSwatch(
    colour: Color,
    label: String,
    selected: Boolean,
    wallpaper: Boolean,
    onClick: () -> Unit,
) {
    val ring = MaterialTheme.colorScheme.primary
    val mark = if (colour.luminance() > 0.5f) Color.Black else Color.White
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .border(BorderStroke(if (selected) 3.dp else 1.dp, if (selected) ring else MaterialTheme.colorScheme.outlineVariant), CircleShape)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(if (selected) 40.dp else 44.dp).clip(CircleShape).background(colour),
            contentAlignment = Alignment.Center,
        ) {
            when {
                selected -> Icon(Symbols.Check, contentDescription = null, tint = mark, modifier = Modifier.size(22.dp))
                wallpaper -> Icon(Symbols.Palette, contentDescription = null, tint = mark, modifier = Modifier.size(20.dp))
            }
        }
    }
}
