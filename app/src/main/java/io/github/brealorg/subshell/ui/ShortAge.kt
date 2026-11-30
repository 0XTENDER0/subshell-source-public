package io.github.brealorg.subshell.ui

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import io.github.brealorg.subshell.R

/**
 * SHORTAGE01_SHORT_AGES_ARE_SHOWN_IN_THE_APPS_LANGUAGE_V1 (owner 2026-11-29, "fix it all"):
 * rows show an age like "5m", "3h", "2d", "4w", "3mo", "1y" or "now". The data layer and
 * the cache keep that English code (the cache codec stores it), so it is translated where
 * it is shown, as the account age is (TRANSLATE14_ACCOUNT_AGE_IS_SHOWN_THROUGH_PLURALS_V1).
 * Anything that is not such a code is shown as it is.
 */
internal fun shortAgeText(stored: String, resources: Resources): String {
    val trimmed = stored.trim()
    if (trimmed.equals("now", ignoreCase = true) || trimmed.equals("just now", ignoreCase = true)) {
        return resources.getString(R.string.short_age_now)
    }
    val match = SHORT_AGE_CODE.matchEntire(trimmed) ?: return stored
    val count = match.groupValues[1].toIntOrNull() ?: return stored
    val plural = when (match.groupValues[2]) {
        "m" -> R.plurals.short_age_minutes
        "h" -> R.plurals.short_age_hours
        "d" -> R.plurals.short_age_days
        "w" -> R.plurals.short_age_weeks
        "mo" -> R.plurals.short_age_months
        else -> R.plurals.short_age_years
    }
    return resources.getQuantityString(plural, count, count)
}

/** [shortAgeText] with the composition's resources. */
@Composable
internal fun shortAge(stored: String): String = shortAgeText(stored, LocalResources.current)

private val SHORT_AGE_CODE = Regex("""(\d{1,6})(mo|m|h|d|w|y)""")
