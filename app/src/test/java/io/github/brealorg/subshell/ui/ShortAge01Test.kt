package io.github.brealorg.subshell.ui

import android.app.Application
import android.content.res.Configuration
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.ui.components.moderatorLogRelativeAgeLabel
import io.github.brealorg.subshell.widget.widgetAge
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SHORTAGE01_SHORT_AGES_ARE_SHOWN_IN_THE_APPS_LANGUAGE_V1 (owner 2026-11-29, "fix it all"). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShortAge01Test {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun resources(tag: String): Resources {
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(tag))
        return context.createConfigurationContext(configuration).resources
    }

    @Test
    fun englishReadsAsBefore() {
        val en = resources("en")
        assertEquals(
            listOf("now", "5m", "3h", "2d", "4w", "3mo", "1y"),
            listOf("now", "5m", "3h", "2d", "4w", "3mo", "1y").map { shortAgeText(it, en) },
        )
    }

    @Test
    fun norwegianAndSpanishReadTheirOwn() {
        val nb = resources("nb")
        assertEquals(
            listOf("nå", "5 min", "3 t", "2 d", "4 u", "3 md", "1 år"),
            listOf("now", "5m", "3h", "2d", "4w", "3mo", "1y").map { shortAgeText(it, nb) },
        )
        val es = resources("es-419")
        assertEquals(listOf("ahora", "1 mes", "3 meses", "4 sem"), listOf("now", "1mo", "3mo", "4w").map { shortAgeText(it, es) })
    }

    @Test
    fun whatIsNotAnAgeCodeIsShownAsItIs() {
        val nb = resources("nb")
        assertEquals(listOf("—", "", "14:05", "12 Nov"), listOf("—", "", "14:05", "12 Nov").map { shortAgeText(it, nb) })
    }

    @Test
    fun theProducersCodesAreAllUnderstood() {
        val nb = resources("nb")
        val now = 2_000_000_000L
        assertEquals("3 t", shortAgeText(widgetAge(now - 3 * 3_600, now)!!, nb))
        assertEquals("nå", shortAgeText(moderatorLogRelativeAgeLabel(now - 10, now), nb))
        assertEquals("2 d", shortAgeText(io.github.brealorg.subshell.data.network.reddit.redditRelativeAgeLabel(now, now - 2 * 86_400), nb))
    }
}
