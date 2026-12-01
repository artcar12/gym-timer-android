package io.github.artcar12.gymtimer.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

private fun notificationsAllowed(context: Context) =
    Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun fullScreenAllowed(context: Context) =
    Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

private fun unrestrictedBattery(context: Context) =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

private const val PREFS = "ui"
private const val KEY_SLEEPING_APPS_SEEN = "sleeping_apps_card_dismissed"

/**
 * doc-1: on Samsung, a one-time card about "Never sleeping apps". Hidden once dismissed, and while the app's battery
 * use is Unrestricted (One UI never puts an unrestricted app to sleep).
 */
fun shouldShowSleepingAppsCard(
    manufacturer: String,
    unrestricted: Boolean,
    dismissed: Boolean,
) = manufacturer.equals("samsung", ignoreCase = true) && !unrestricted && !dismissed

/** What the alarm needs from the user, re-checked every time the app comes back to the foreground. */
class AlarmPermissions(
    private val context: Context,
    private val manufacturer: String = Build.MANUFACTURER,
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    var notifications by mutableStateOf(notificationsAllowed(context))
    var fullScreen by mutableStateOf(fullScreenAllowed(context))
    var sleepingAppsCard by mutableStateOf(sleepingAppsCard())

    private fun sleepingAppsCard() =
        shouldShowSleepingAppsCard(
            manufacturer,
            unrestrictedBattery(context),
            prefs.getBoolean(KEY_SLEEPING_APPS_SEEN, false),
        )

    fun refresh() {
        notifications = notificationsAllowed(context)
        fullScreen = fullScreenAllowed(context)
        sleepingAppsCard = sleepingAppsCard()
    }

    fun dismissSleepingAppsCard() {
        prefs.edit().putBoolean(KEY_SLEEPING_APPS_SEEN, true).apply()
        sleepingAppsCard = false
    }
}

/**
 * Returns a hook to call before every Start: on the first one it asks for notification permission (doc-1:
 * asked on first Start, not at launch). Shows banners for anything missing.
 */
@Composable
fun rememberAlarmPermissions(): Pair<AlarmPermissions, () -> Unit> {
    val context = LocalContext.current
    val perms = remember { AlarmPermissions(context) }
    var asked by remember { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { perms.refresh() }
    LifecycleResumeEffect(Unit) {
        perms.refresh()
        onPauseOrDispose { }
    }
    val beforeStart = {
        if (Build.VERSION.SDK_INT >= 33 && !perms.notifications && !asked) {
            asked = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    return perms to beforeStart
}

@Composable
fun PermissionBanners(
    perms: AlarmPermissions,
    error: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(modifier.fillMaxWidth()) {
        if (error != null) Banner(error, null, onAction = null)
        if (!perms.notifications) {
            Banner(
                "Notifications are off. The alarm still sounds, but the screen won't wake and there's no countdown on the lock screen.",
                "Settings",
            ) {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        } else if (!perms.fullScreen && Build.VERSION.SDK_INT >= 34) {
            Banner("Full-screen alarms are off, so the alarm won't show over the lock screen.", "Allow") {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                        Uri.parse("package:${context.packageName}"),
                    ),
                )
            }
        }
        if (perms.sleepingAppsCard) {
            Banner(
                "Samsung can put Gym Timer to sleep and delay the alarm. In App info, open Battery and choose " +
                    "Unrestricted (or add the app to Never sleeping apps in Battery settings).",
                "App info",
                secondAction = "Got it" to perms::dismissSleepingAppsCard,
            ) {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                )
            }
        }
    }
}

@Composable
private fun Banner(
    text: String,
    action: String?,
    secondAction: Pair<String, () -> Unit>? = null,
    onAction: (() -> Unit)?,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(text, color = MaterialTheme.colorScheme.onErrorContainer)
            Row {
                if (action != null && onAction != null) {
                    TextButton(onClick = onAction) { Text(action) }
                }
                if (secondAction != null) {
                    TextButton(onClick = secondAction.second) { Text(secondAction.first) }
                }
            }
        }
    }
}
