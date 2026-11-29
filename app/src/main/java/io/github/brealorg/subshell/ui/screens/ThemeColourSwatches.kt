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
import io.github.brealorg.subshell.ui.theme.ThemeMode
import io.github.brealorg.subshell.ui.theme.ThemeColour
import io.github.brealorg.subshell.ui.theme.ThemeContrast
import io.github.brealorg.subshell.ui.theme.ThemeStyle
import io.github.brealorg.subshell.ui.theme.isDarkScheme
import io.github.brealorg.subshell.ui.theme.systemContrastSupported

/*
 * APPEARANCE01_THE_THEME_IS_ON_THE_APPEARANCE_PAGE_V1: the Theme & colours page is gone; its colour
 * swatches are used by the Appearance page (SettingsScreen).
 */

/** The wallpaper swatch (Android 12+) and the nine basic colours, one radio group. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThemeColourSwatches(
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
