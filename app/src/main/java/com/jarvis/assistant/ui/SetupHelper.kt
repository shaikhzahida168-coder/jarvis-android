package com.jarvis.assistant.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.jarvis.assistant.accessibility.JarvisAccessibilityService

/**
 * Opens the right settings pages, with fallbacks, because vivo's menus
 * (Funtouch OS / OriginOS) differ between versions.
 */
object SetupHelper {

    fun hasPermission(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun canDrawOverlays(context: Context) = Settings.canDrawOverlays(context)

    fun isIgnoringBatteryOptimizations(context: Context): Boolean =
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)

    /** True if Jarvis is switched on in Accessibility settings. */
    fun isAccessibilityEnabled(context: Context): Boolean {
        if (JarvisAccessibilityService.isRunning()) return true
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { it.startsWith(context.packageName + "/") }
    }

    /** True if Jarvis may read notifications (Settings > Notification access). */
    fun isNotificationAccessEnabled(context: Context): Boolean =
        androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun openNotificationAccess(context: Context) = tryOpen(
        context,
        listOf(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), appDetailsIntent(context)),
    )

    /** Tries each intent in order until one opens. Returns true if any worked. */
    private fun tryOpen(context: Context, intents: List<Intent>): Boolean {
        for (i in intents) {
            try {
                context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: ActivityNotFoundException) {
                // try the next one
            } catch (e: SecurityException) {
                // not exported on this phone: try the next one
            }
        }
        return false
    }

    fun appDetailsIntent(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    /** Opens Jarvis's App info page (for "Allow restricted settings", permissions...). */
    fun openAppInfo(context: Context) = tryOpen(context, listOf(appDetailsIntent(context)))

    fun openOverlaySettings(context: Context) = tryOpen(
        context,
        listOf(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
            appDetailsIntent(context),
        ),
    )

    fun openAccessibilitySettings(context: Context) = tryOpen(
        context, listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), Intent(Settings.ACTION_SETTINGS)),
    )

    /** Standard Android "ignore battery optimization" request. */
    @SuppressLint("BatteryLife")
    fun requestIgnoreBatteryOptimizations(context: Context) = tryOpen(
        context,
        listOf(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            appDetailsIntent(context),
        ),
    )

    /**
     * vivo: Battery > Background power consumption management > Jarvis > Allow.
     * Different vivo versions use different screens, so we try them one by one.
     */
    fun openVivoBackgroundPower(context: Context) = tryOpen(
        context,
        listOf(
            component("com.vivo.abe", "com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity"),
            component("com.iqoo.powersaving", "com.iqoo.powersaving.PowerSavingManagerActivity"),
            component("com.vivo.abeui", "com.vivo.abeui.highpower.ExcessivePowerManagerActivity"),
            Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
            Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
            appDetailsIntent(context),
        ),
    )

    /** vivo: i Manager > App manager > Autostart (Auto-launch) > Jarvis ON. */
    fun openVivoAutostart(context: Context) = tryOpen(
        context,
        listOf(
            component("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            component("com.iqoo.secure", "com.iqoo.secure.safeguard.PurviewTabActivity"),
            component("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.PurviewTabActivity"),
            appDetailsIntent(context),
        ),
    )

    private fun component(pkg: String, cls: String) = Intent().setComponent(ComponentName(pkg, cls))

    /** The normal runtime permissions Jarvis uses, with a friendly name. */
    fun runtimePermissions(): List<Pair<String, String>> = buildList {
        add("Microphone" to Manifest.permission.RECORD_AUDIO)
        add("Contacts (to call by name)" to Manifest.permission.READ_CONTACTS)
        add("Phone (to place calls)" to Manifest.permission.CALL_PHONE)
        add("SMS (to send messages)" to Manifest.permission.SEND_SMS)
        if (Build.VERSION.SDK_INT >= 33) add("Notifications" to Manifest.permission.POST_NOTIFICATIONS)
    }
}
