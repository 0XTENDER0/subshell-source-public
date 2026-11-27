package io.github.brealorg.subshell.update

import io.github.brealorg.subshell.ui.UiText
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.brealorg.subshell.BuildConfig
import io.github.brealorg.subshell.MainActivity
import io.github.brealorg.subshell.R

internal const val UPDATE01_ACTION_OPEN_UPDATE =
    "io.github.brealorg.subshell.action.OPEN_UPDATE"
internal const val UPDATE01_EXTRA_VERSION_CODE =
    "io.github.brealorg.subshell.extra.UPDATE_VERSION_CODE"
internal const val UPDATE01_EXTRA_VERSION_NAME =
    "io.github.brealorg.subshell.extra.UPDATE_VERSION_NAME"
internal const val UPDATE01_EXTRA_RELEASE_URL =
    "io.github.brealorg.subshell.extra.UPDATE_RELEASE_URL"

internal object UpdateNotificationCenter {
    internal const val CHANNEL_ID = "subshell_app_updates_v1"
    private const val NOTIFICATION_ID = 0x55A1
    private const val REQUEST_CODE = 0x55A1

    private const val CONFIRMATION_NOTIFICATION_ID = 0x55A2

    /**
     * APPLOCKAUDIT01_A_CONFIRMATION_AFTER_A_PROCESS_DEATH_IS_NOTIFIED_V1: Android's install question
     * for an update this process does not know (it was started again for the answer). Without the
     * notification permission it tries to open the question itself, as the in-process path does.
     */
    fun postConfirmation(context: Context, confirm: Intent): Boolean {
        val appContext = context.applicationContext
        if (!canPost(appContext)) {
            return runCatching { appContext.startActivity(Intent(confirm).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        }
        ensureChannel(appContext)
        val open = PendingIntent.getActivity(
            appContext,
            CONFIRMATION_NOTIFICATION_ID,
            Intent(confirm).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_subshell)
            .setContentTitle(appContext.getString(R.string.update_notification_confirm))
            .setContentText(appContext.getString(R.string.upd_android_is_waiting_for_you_to))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        return runCatching {
            NotificationManagerCompat.from(appContext).notify(CONFIRMATION_NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    fun cancelConfirmation(context: Context) {
        NotificationManagerCompat.from(context.applicationContext).cancel(CONFIRMATION_NOTIFICATION_ID)
    }

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context.applicationContext).cancel(NOTIFICATION_ID)
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(NotificationManager::class.java)
            ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                appContext.getString(R.string.update_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = appContext.getString(R.string.update_channel_description)
            },
        )
    }

    fun canPost(context: Context): Boolean {
        val appContext = context.applicationContext
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(appContext).areNotificationsEnabled()
    }

    fun postAvailable(
        context: Context,
        release: UpdateManifestRelease,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
    ): Boolean {
        val appContext = context.applicationContext
        if (!canPost(appContext)) return false

        ensureChannel(appContext)

        val intent = Intent(appContext, MainActivity::class.java)
            .setAction(UPDATE01_ACTION_OPEN_UPDATE)
            .putExtra(UPDATE01_EXTRA_VERSION_CODE, release.versionCode)
            .putExtra(UPDATE01_EXTRA_VERSION_NAME, release.versionName)
            .putExtra(UPDATE01_EXTRA_RELEASE_URL, release.releaseUrl)

        val pendingIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_subshell)
            .setContentTitle(updateNotificationTitle(release, currentVersionCode).resolve(appContext))
            .setContentText(updateNotificationText(release, currentVersionCode).resolve(appContext))
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    // UPDATE09_KNOWN_BAD_VERSION_ADVISORY_V1
                    release.advisoryFor(currentVersionCode)?.message ?: release.headline,
                ),
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()

        return runCatching {
            NotificationManagerCompat.from(appContext)
                .notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }
}

/**
 * UPDATE08_UPDATE_DIALOG_ASKS_FOR_NOTIFICATIONS_V1 (owner): a reader who never
 * allowed notifications (Subshell otherwise asks only for a signed-in
 * account's inbox) hears of the next release only inside the app. The update
 * dialog offers "Notify me next time": Android's question while it can still
 * be asked, Subshell's notification settings once it cannot.
 */
internal enum class UpdateNotificationOptIn { NONE, ASK, OPEN_SETTINGS }

internal fun updateNotificationOptIn(
    sdkInt: Int,
    permissionGranted: Boolean,
    notificationsEnabled: Boolean,
    askedBefore: Boolean,
    showRationale: Boolean,
): UpdateNotificationOptIn {
    val permissionNeeded = sdkInt >= Build.VERSION_CODES.TIRAMISU && !permissionGranted
    return when {
        !permissionNeeded && notificationsEnabled -> UpdateNotificationOptIn.NONE
        // After a refusal Android still asks while it shows a rationale; once
        // it stops (a second refusal), only the system settings can allow it.
        permissionNeeded && (!askedBefore || showRationale) -> UpdateNotificationOptIn.ASK
        else -> UpdateNotificationOptIn.OPEN_SETTINGS
    }
}

internal fun appNotificationSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

internal fun updateNotificationTitle(release: UpdateManifestRelease, currentVersionCode: Int): UiText =
    if (release.advisoryFor(currentVersionCode) != null) {
        UiText.Resource(R.string.update_notification_known_problem)
    } else {
        UiText.Resource(R.string.update_notification_available)
    }

internal fun updateNotificationText(release: UpdateManifestRelease, currentVersionCode: Int): UiText =
    if (release.advisoryFor(currentVersionCode) != null) {
        UiText.Resource(R.string.update_notification_fixes_it, release.versionName)
    } else {
        UiText.Resource(R.string.update_notification_ready, release.versionName)
    }
