package io.github.brealorg.subshell.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.ui.symbols.Symbols
import androidx.compose.ui.res.stringResource

/**
 * CONTENTFILTERLOOK01_FILTERS_ARE_INPUT_CHIPS_V1 (owner 2026-11-29: the filter pages were
 * "ikke material design"): what the reader typed in is shown as Material 3 input chips, the
 * component for user-entered items, each with its own remove.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ContentFilterEntryChips(
    entries: List<ContentFilterEntryView>,
    modifier: Modifier = Modifier,
    onRemove: (ContentFilterEntryView) -> Unit,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        entries.forEach { entry ->
            val remove = stringResource(R.string.scr_remove, entry.spokenLabel())
            // PRERELEASE01_ONLY_THE_CROSS_REMOVES_A_FILTER_V1 (review before 1.0.10, owner OK): a
            // tap anywhere on the chip removed the filter at once, with no undo; Material 3's
            // input chip removes through its trailing icon.
            InputChip(
                selected = false,
                onClick = {},
                label = {
                    Text(
                        entry.community?.let { community ->
                            stringResource(R.string.content_filter_chip_in_community, entry.value, community)
                        } ?: entry.value,
                    )
                },
                trailingIcon = {
                    Icon(
                        Symbols.Close,
                        contentDescription = remove,
                        // The cross's own small target: a 48 dp one covered the whole of a
                        // short chip, so a tap on the text removed the filter again.
                        modifier = Modifier
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .clickable(role = Role.Button, onClick = { onRemove(entry) })
                            .padding(3.dp)
                            .size(InputChipDefaults.IconSize),
                    )
                },
            )
        }
    }
}

/** The same small primary heading the settings pages use (the filter pages had large titles). */
@Composable
internal fun ContentFilterSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 14.dp, bottom = 5.dp),
    )
}
