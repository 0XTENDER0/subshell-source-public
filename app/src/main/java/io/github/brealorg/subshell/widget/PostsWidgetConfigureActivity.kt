package io.github.brealorg.subshell.widget

import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import io.github.brealorg.subshell.applock.appUnlockPromptInfo
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import io.github.brealorg.subshell.ui.symbols.Symbols
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import kotlinx.coroutines.launch

/**
 * ISSUE267_POSTS_WIDGET_PICKS_ITS_PLACE_V1: where a Posts widget takes its
 * posts from — Home or one of the reader's joined communities (hidden ones
 * left out). Optional when the widget is added (it starts on Home); the
 * launcher offers it again from the widget's "Reconfigure" (both from Android 12:
 * xml-v31/posts_widget_info.xml). The launcher
 * starts it, so it is exported; it acts only on a widget of this app's own
 * Posts provider.
 */
class PostsWidgetConfigureActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // WIDGETAUDIT01_A_CHOICE_SURVIVES_A_RECREATION_V1 (code review 2026-11-29): a recreation
        // between the pick and the finish set the result back to cancelled and showed the picker
        // again, so the launcher could drop a widget whose place was already stored.
        chosen = savedInstanceState?.getBoolean(CHOSEN_STATE_KEY) == true
        setResult(if (chosen) RESULT_OK else RESULT_CANCELED, resultIntent(appWidgetId))
        if (!isOwnPostsWidget(this, appWidgetId)) {
            finish()
            return
        }
        if (chosen) {
            updateWidgetAndFinish(appWidgetId)
            return
        }
        enableEdgeToEdge()
        // APPLOCKAUDIT01_THE_WIDGET_SETUP_ASKS_FOR_THE_UNLOCK_V1 (code review 2026-11-25): the
        // launcher starts this from the home screen, and it listed the joined communities with the
        // app lock on. With the lock on it asks for the device unlock first; a cancel leaves the
        // widget as it was. With no screen lock on the phone the lock cannot be enforced (as the app).
        unlocked = savedInstanceState?.getBoolean(UNLOCKED_STATE_KEY) == true
        if (!unlocked && postsWidgetSetupNeedsUnlock(this)) {
            // A recreation while the prompt is open keeps that prompt; this only answers it.
            val prompt = BiometricPrompt(
                this,
                ContextCompat.getMainExecutor(this),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        unlocked = true
                        showPicker(appWidgetId)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        finish()
                    }
                },
            )
            if (savedInstanceState == null) prompt.authenticate(appUnlockPromptInfo(this))
            return
        }
        showPicker(appWidgetId)
    }

    private var unlocked = false
    private var chosen = false

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(UNLOCKED_STATE_KEY, unlocked)
        outState.putBoolean(CHOSEN_STATE_KEY, chosen)
    }

    private fun showPicker(appWidgetId: Int) {
        // WIDGETAUDIT01_THE_WIDGET_SETUP_WEARS_THE_READERS_THEME_V1 (code review 2026-11-29): it
        // always used wallpaper colours, the system's light or dark and the default sizes.
        setContent {
            // PRERELEASE01_THE_WIDGET_SETUP_READS_ITS_THEME_OFF_THE_MAIN_THREAD_V1 (review before
            // 1.0.10): the first settings read parsed the file before the first frame. Nothing
            // is drawn until the theme is read (no flash of the wrong one).
            val stored by androidx.compose.runtime.produceState<io.github.brealorg.subshell.ui.SubshellSettings?>(null) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    storedThemeSettings(
                        io.github.brealorg.subshell.data.privateprefs.SealedKeysPreferences.of(applicationContext),
                    )
                }
            }
            val theme = stored ?: return@setContent
            SubshellTheme(
                mode = theme.themeMode,
                dynamicColor = theme.dynamicColor,
                pureBlack = theme.pureBlackDarkTheme,
                textScale = theme.appTextScale.factor,
                uiScale = theme.appUiScale.factor,
                palette = io.github.brealorg.subshell.ui.theme.ThemePalette(theme.themeColour, theme.themeStyle, theme.themeContrast),
            ) {
                var communities by remember { mutableStateOf<List<String>?>(null) }
                LaunchedEffect(Unit) {
                    communities = SubshellWidgetData.joinedCommunities(applicationContext)
                        .map { community -> community.name.removePrefix("r/") }
                }
                PostsWidgetSourcePicker(
                    current = PostsWidgetSourceStore.read(applicationContext, appWidgetId),
                    communities = communities,
                    onPick = { source -> choose(appWidgetId, source) },
                )
            }
        }
    }

    private fun choose(appWidgetId: Int, source: PostsWidgetSource) {
        PostsWidgetSourceStore.write(applicationContext, appWidgetId, source)
        // OFFLINEAUDIT01_A_WIDGET_READ_LETS_CANCELLATION_THROUGH_V1: the choice is stored, so the
        // result says so at once; a cancelled draw (the activity went) stays cancelled.
        setResult(RESULT_OK, resultIntent(appWidgetId))
        chosen = true
        // OFFLINEAUDIT01_A_RUNNING_WIDGET_READS_ITS_DATA_AGAIN_V1: a running session reads the new source.
        SubshellWidgets.markChanged()
        updateWidgetAndFinish(appWidgetId)
    }

    private fun updateWidgetAndFinish(appWidgetId: Int) {
        lifecycleScope.launch {
            widgetReadOrNull {
                val glanceId = GlanceAppWidgetManager(applicationContext).getGlanceIdBy(appWidgetId)
                PostsWidget().update(applicationContext, glanceId)
            }
            finish()
        }
    }

    private fun resultIntent(appWidgetId: Int): Intent =
        Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
}

private const val UNLOCKED_STATE_KEY = "unlocked"
private const val CHOSEN_STATE_KEY = "chosen"

/** The reader's theme choices as stored (Appearance); defaults for what was never set. */
internal fun storedThemeSettings(preferences: android.content.SharedPreferences): io.github.brealorg.subshell.ui.SubshellSettings {
    val booleans = listOf(
        io.github.brealorg.subshell.ui.SubshellSettings.DYNAMIC_COLOR,
        io.github.brealorg.subshell.ui.SubshellSettings.PURE_BLACK_DARK_THEME,
    )
    val strings = listOf(
        io.github.brealorg.subshell.ui.SubshellSettings.THEME_MODE,
        io.github.brealorg.subshell.ui.SubshellSettings.THEME_COLOUR,
        io.github.brealorg.subshell.ui.SubshellSettings.THEME_STYLE,
        io.github.brealorg.subshell.ui.SubshellSettings.THEME_CONTRAST,
        io.github.brealorg.subshell.ui.SubshellSettings.APP_TEXT_SCALE,
        io.github.brealorg.subshell.ui.SubshellSettings.APP_UI_SCALE,
    )
    return widgetReadOrNull {
        val stored = booleans.filter(preferences::contains).associateWith { key -> preferences.getBoolean(key, false).toString() } +
            strings.mapNotNull { key -> preferences.getString(key, null)?.let { value -> key to value } }
        io.github.brealorg.subshell.ui.SubshellSettings.fromStorageMap(
            io.github.brealorg.subshell.ui.SubshellSettings().toStorageMap() + stored,
        )
    } ?: io.github.brealorg.subshell.ui.SubshellSettings()
}

/** APPLOCKAUDIT01_THE_WIDGET_SETUP_ASKS_FOR_THE_UNLOCK_V1 */
internal fun postsWidgetSetupNeedsUnlock(context: Context): Boolean {
    // As STRICTMODE02: whether to ask must be known before anything is drawn; one small file.
    val policy = android.os.StrictMode.allowThreadDiskReads()
    val enabled = try {
        io.github.brealorg.subshell.applock.AppLockSettingsStore.read(context).enabled
    } finally {
        android.os.StrictMode.setThreadPolicy(policy)
    }
    return enabled && io.github.brealorg.subshell.applock.deviceUnlockAvailable(context)
}

internal fun isOwnPostsWidget(context: Context, appWidgetId: Int): Boolean {
    if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return false
    val provider = AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)?.provider
    return provider == ComponentName(context, PostsWidgetReceiver::class.java)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PostsWidgetSourcePicker(
    current: PostsWidgetSource,
    communities: List<String>?,
    onPick: (PostsWidgetSource) -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf("") }
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.sw_show_posts_from)) }) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = filter,
                onValueChange = { value -> filter = value },
                label = { Text(stringResource(R.string.sw_find_a_community)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val query = filter.trim().removePrefix("r/").lowercase()
            val shown = communities.orEmpty().filter { name -> query.isEmpty() || query in name.lowercase() }
            LazyColumn(Modifier.fillMaxSize()) {
                if (query.isEmpty()) {
                    item(key = "home") {
                        SourceRow(
                            label = stringResource(R.string.sw_home),
                            supporting = stringResource(R.string.widget_your_home_feed),
                            selected = current.community == null,
                            onClick = { onPick(PostsWidgetSource.Home) },
                        )
                        HorizontalDivider()
                    }
                }
                when {
                    communities == null -> item(key = "loading") {
                        ListItem(
                            content = { Text(stringResource(R.string.sw_loading_your_communities)) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        )
                    }
                    shown.isEmpty() -> item(key = "none") {
                        ListItem(
                            content = {
                                Text(stringResource(if (communities.isEmpty()) R.string.widget_no_joined_communities else R.string.widget_no_community_matches))
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        )
                    }
                    // OFFLINEAUDIT01_A_COMMUNITY_CALLED_HOME_HAS_ITS_OWN_KEY_V1 (code review
                    // 2026-11-26): r/home's key was the Home row's, and the picker crashed.
                    else -> items(shown, key = { name -> "r/" + name.lowercase() }) { name ->
                        SourceRow(
                            label = "r/$name",
                            supporting = null,
                            selected = current.community.equals(name, ignoreCase = true),
                            onClick = { onPick(PostsWidgetSource(community = name)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceRow(label: String, supporting: String?, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        content = {
            Text(
                text = label,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        },
        supportingContent = supporting?.let { text -> { Text(text) } },
        trailingContent = if (selected) ({ Icon(Symbols.Check, contentDescription = stringResource(R.string.sw_shown_now), tint = MaterialTheme.colorScheme.primary) }) else null,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}
