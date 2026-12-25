package me.nxtcoder17.fsg.service

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log

/**
 * Toggles the Full Screen Gestures accessibility service together with navigation mode.
 *
 * On  -> accessibility service enabled + full-gesture navigation.
 * Off -> accessibility service disabled + 3-button navigation.
 *
 * Both operations need WRITE_SECURE_SETTINGS (granted once over adb). Turning the service
 * off additionally uses AccessibilityService.disableSelf() when it is connected.
 */
object GestureModeControl {

    private const val TAG = "GestureModeControl"
    private const val FORCE_FSG_NAV_BAR = "force_fsg_nav_bar"
    private const val NAVIGATION_MODE = "navigation_mode"
    private const val NAV_MODE_3_BUTTON = 0
    private const val NAV_MODE_GESTURE = 2
    private const val REBIND_DELAY_MS = 400L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val operationLock = Any()
    private var operationId = 0

    private fun nextOperationId(): Int = synchronized(operationLock) { ++operationId }

    private fun currentOperationId(): Int = synchronized(operationLock) { operationId }

    fun componentName(context: Context): ComponentName =
        ComponentName(context, GestureAccessibilityService::class.java)

    /**
     * State is read from the secure settings rather than AccessibilityManager, whose cached
     * service list can lag right after a toggle and make the tile flip the wrong way.
     */
    fun isEnabled(context: Context): Boolean {
        return try {
            val component = componentName(context)
            val listed = enabledServices(context).any {
                ComponentName.unflattenFromString(it) == component
            }
            if (!listed) {
                false
            } else {
                val accessibilityEnabled = Settings.Secure.getInt(
                    context.contentResolver,
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    0
                ) == 1
                // isRunning covers the short window where the platform has not persisted
                // ACCESSIBILITY_ENABLED yet. It is persisted in prefs so it works across
                // the service's separate process.
                accessibilityEnabled || GestureAccessibilityService.isRunning(context)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not read accessibility state", e)
            false
        }
    }

    fun canWriteSecureSettings(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    /** Returns true when the change was requested, false when it could not be written. */
    fun setEnabled(context: Context, enabled: Boolean): Boolean {
        if (!canWriteSecureSettings(context)) {
            Log.w(TAG, "WRITE_SECURE_SETTINGS is not granted")
            return false
        }

        val appContext = context.applicationContext
        nextOperationId()
        return if (enabled) enable(appContext) else disable(appContext)
    }

    private fun disable(context: Context): Boolean {
        // Preferred path: let the platform disable and unbind the service for us.
        if (GestureAccessibilityService.requestDisable()) {
            Log.d(TAG, "disableSelf() requested")
            // Also remove it from the list immediately so apps checking the setting see it off
            // without waiting for the platform to persist the change.
            writeEnabledState(context, enabled = false)
            applyNavigationMode(context, false)
            return true
        }

        Log.d(TAG, "Service is not connected; removing it from the enabled list")
        if (!writeEnabledState(context, enabled = false)) return false
        applyNavigationMode(context, false)
        return true
    }

    private fun enable(context: Context): Boolean {
        val component = componentName(context)
        val services = enabledServices(context)
        val alreadyListed = services.any { ComponentName.unflattenFromString(it) == component }

        if (alreadyListed) {
            // Listed but the master toggle is off (for example after the service crashed).
            // Remove it briefly, then add it back so the system rebinds it.
            Log.d(TAG, "Service listed but not active; forcing a rebind")
            writeServices(context, services.filterNot { ComponentName.unflattenFromString(it) == component })
            val rebindOperation = currentOperationId()
            mainHandler.postDelayed({
                if (rebindOperation != currentOperationId()) return@postDelayed
                val current = enabledServices(context)
                writeServices(
                    context,
                    current.filterNot { ComponentName.unflattenFromString(it) == component } +
                        component.flattenToString()
                )
                applyNavigationMode(context, true)
            }, REBIND_DELAY_MS)
            return true
        }

        if (!writeEnabledState(context, enabled = true)) return false
        applyNavigationMode(context, true)
        return true
    }

    private fun writeEnabledState(context: Context, enabled: Boolean): Boolean {
        val component = componentName(context)
        val services = enabledServices(context)
            .filterNot { ComponentName.unflattenFromString(it) == component }
            .toMutableList()

        if (enabled) {
            services.add(component.flattenToString())
        }

        return writeServices(context, services)
    }

    private fun writeServices(context: Context, services: List<String>): Boolean = try {
        val resolver = context.contentResolver
        Settings.Secure.putString(
            resolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            services.joinToString(":")
        )
        Settings.Secure.putInt(
            resolver,
            Settings.Secure.ACCESSIBILITY_ENABLED,
            if (services.isEmpty()) 0 else 1
        )
        true
    } catch (e: Exception) {
        Log.e(TAG, "Failed to write enabled accessibility services", e)
        false
    }

    /**
     * On -> full-gesture navigation, off -> 3-button navigation.
     *
     * Best-effort: accessibility is the critical part, so a ROM that rejects one of the
     * navigation settings should not make the whole toggle fail.
     */
    private fun applyNavigationMode(context: Context, gestureMode: Boolean) {
        val resolver = context.contentResolver
        val navigationMode = if (gestureMode) NAV_MODE_GESTURE else NAV_MODE_3_BUTTON
        try {
            Settings.Global.putInt(resolver, FORCE_FSG_NAV_BAR, if (gestureMode) 1 else 0)
            Settings.Global.putInt(resolver, NAVIGATION_MODE, navigationMode)
            Settings.Secure.putInt(resolver, NAVIGATION_MODE, navigationMode)
            Log.d(TAG, "navigation_mode=$navigationMode")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply navigation mode", e)
        }
    }

    private fun enabledServices(context: Context): List<String> =
        Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        )
            ?.split(':')
            ?.filter { it.isNotBlank() }
            ?: emptyList()
}
