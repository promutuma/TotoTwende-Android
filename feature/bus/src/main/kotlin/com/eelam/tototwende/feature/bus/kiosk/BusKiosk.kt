package com.eelam.tototwende.feature.bus.kiosk

import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

/** How firmly the tablet is held in TotoTwende (shown in Diagnostics). */
enum class KioskState {
    /** Lock Task allowed by the school's device policy (AMAPI) or a lab device owner. */
    LOCKED,

    /** Screen pinning: the fallback without a device policy. Weaker: can be unpinned. */
    PINNED,

    /** Not held. */
    OFF,
}

/**
 * Bus-mode kiosk (notes 07 §2.1.3). The preferred set-up is a tablet enrolled in EELAM's
 * Android Management API enterprise: its policy allowlists TotoTwende for Lock Task, so
 * [enter] locks without asking. Without that, Android falls back to **screen pinning**,
 * which asks once per pin and can be undone by a person who knows the gesture: weaker, as
 * the notes say. For restarting after a reboot without a device policy, the tablet can also
 * make TotoTwende its **home app** ([HOME_ALIAS], enabled only in bus mode).
 */
object BusKiosk {
    private const val TAG = "TotoKiosk"

    /** `activity-alias` in the app manifest: a HOME entry, enabled only while in bus mode. */
    private const val HOME_ALIAS = "com.eelam.tototwende.BusHomeAlias"

    /** Debug-only device admin, for `adb shell dpm set-device-owner` on lab tablets. */
    private const val LAB_ADMIN = "com.eelam.tototwende.feature.bus.kiosk.LabDeviceAdminReceiver"

    fun state(context: Context): KioskState = when (context.getSystemService(ActivityManager::class.java).lockTaskModeState) {
        ActivityManager.LOCK_TASK_MODE_LOCKED -> KioskState.LOCKED
        ActivityManager.LOCK_TASK_MODE_PINNED -> KioskState.PINNED
        else -> KioskState.OFF
    }

    /** True when a device policy allows Lock Task without asking (AMAPI kiosk or lab owner). */
    fun policyAllowsLock(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java).isLockTaskPermitted(context.packageName)

    /** Locks the tablet into TotoTwende; screen pinning (asks the user) without a policy. */
    fun enter(activity: Activity) {
        allowlistIfLabOwner(activity)
        if (state(activity) != KioskState.OFF) return
        runCatching { activity.startLockTask() }.onFailure { Log.w(TAG, "startLockTask failed", it) }
    }

    /** Opens the phone app with [number] filled in (no call permission needed). */
    fun dialIntent(number: String): Intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number.filter { it.isDigit() || it == '+' }, null))

    /**
     * True when this tablet can place a call and the phone app may open: the tablet has
     * telephony, a dialer answers, and the lock allows it (a pin blocks every other app; Lock
     * Task only the apps the device policy does not allowlist).
     */
    fun canDial(context: Context, number: String): Boolean {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return false
        val dialer = dialIntent(number).resolveActivity(context.packageManager)?.packageName ?: return false
        return when (state(context)) {
            KioskState.OFF -> true
            KioskState.PINNED -> false
            KioskState.LOCKED -> context.getSystemService(DevicePolicyManager::class.java).isLockTaskPermitted(dialer)
        }
    }

    /** Releases Lock Task or the pin (bus mode ended: school wipe, or the demo left). */
    fun leave(activity: Activity) {
        if (state(activity) == KioskState.OFF) return
        runCatching { activity.stopLockTask() }.onFailure { Log.w(TAG, "stopLockTask failed", it) }
    }

    /**
     * Bus mode ended (school wipe or demo left): a lab tablet made device owner with adb gives
     * that up too, so it can be used normally again. Production tablets are never owned by
     * TotoTwende (the AMAPI policy app is the owner), so this does nothing there.
     */
    @Suppress("DEPRECATION")
    fun releaseLabOwner(context: Context) {
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        if (!dpm.isDeviceOwnerApp(context.packageName)) return
        runCatching {
            dpm.setLockTaskPackages(ComponentName(context.packageName, LAB_ADMIN), emptyArray())
            dpm.clearDeviceOwnerApp(context.packageName)
        }.onFailure { Log.w(TAG, "lab owner release", it) }
    }

    /**
     * Enables TotoTwende as a possible home app in bus mode only (restart after a reboot).
     * Disabling it closes a screen that was opened as the home app, so callers disable it
     * only while the app is not on screen ([BusModeStartup]).
     */
    fun setHomeAliasEnabled(context: Context, enabled: Boolean) {
        val component = ComponentName(context.packageName, HOME_ALIAS)
        val wanted = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val pm = context.packageManager
        runCatching {
            if (pm.getComponentEnabledSetting(component) != wanted) {
                pm.setComponentEnabledSetting(component, wanted, PackageManager.DONT_KILL_APP)
            }
        }.onFailure { Log.w(TAG, "home alias", it) }
    }

    /** True when TotoTwende is the tablet's default home app (so it opens after a reboot). */
    fun isDefaultHome(context: Context): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == context.packageName
    }

    /** The system screen where the home app is chosen. */
    fun homeSettingsIntent(): Intent = Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Lab tablets only: when this debug build was made device owner with adb, it allowlists
     * itself for Lock Task (production tablets get that from the AMAPI policy instead).
     */
    private fun allowlistIfLabOwner(context: Context) {
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        if (!dpm.isDeviceOwnerApp(context.packageName)) return
        val admin = ComponentName(context.packageName, LAB_ADMIN)
        runCatching {
            if (!dpm.isLockTaskPermitted(context.packageName)) dpm.setLockTaskPackages(admin, arrayOf(context.packageName))
            // Keep the power menu, so the tablet can still be switched off.
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS)
            }
        }.onFailure { Log.w(TAG, "lab allowlist", it) }
    }
}

/**
 * Holds the tablet in TotoTwende while [active] (bus mode, not the demo), and lets go when
 * it turns false (the effect restarts with the new value). Re-checked on every resume, so a
 * pin undone by hand is asked for again.
 */
@Composable
fun BusKioskEffect(active: Boolean) {
    val activity = LocalContext.current.findActivity() ?: return
    LifecycleResumeEffect(active) {
        if (active) BusKiosk.enter(activity) else BusKiosk.leave(activity)
        onPauseOrDispose { }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
