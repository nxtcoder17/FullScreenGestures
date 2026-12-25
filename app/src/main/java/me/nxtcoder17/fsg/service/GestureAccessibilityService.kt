package me.nxtcoder17.fsg.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import java.lang.ref.WeakReference

class GestureAccessibilityService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {

    companion object {
        private const val TAG = "GestureAccessibilityService"
        private const val PREFS_NAME = "fsg_settings"
        private const val KEY_SERVICE_RUNNING = "service_running"
        private const val OVERLAY_REBUILD_DEBOUNCE_MS = 120L

        private val PREF_KEYS = setOf(
            "left_edge_enabled", "right_edge_enabled", "bottom_edge_enabled",
            "left_edge_thickness", "right_edge_thickness", "bottom_edge_thickness",
            "gesture_sensitivity", "haptics_enabled", "visual_feedback_enabled",
            "gesture_color", "side_edge_height"
        )

        private var instanceRef: WeakReference<GestureAccessibilityService>? = null

        /**
         * True while the service is connected. Persisted to SharedPreferences because the
         * service runs in its own process (`:gesture`), so the UI process cannot read a
         * static field. Read via [isRunning] from any process.
         */
        fun isRunning(context: Context): Boolean =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_SERVICE_RUNNING, false)

        /** Turns the service off using the platform API instead of editing secure settings. */
        fun requestDisable(): Boolean {
            val service = instanceRef?.get() ?: return false
            return try {
                service.disableSelf()
                true
            } catch (e: Exception) {
                Log.w(TAG, "disableSelf() failed", e)
                false
            }
        }
    }

    private var windowManager: WindowManager? = null
    private val overlays = mutableMapOf<GestureOverlayView.Edge, GestureOverlayView>()

    private lateinit var prefs: SharedPreferences
    private var destroyed = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val rebuildRunnable = Runnable { updateOverlays() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.d(TAG, "onServiceConnected")
        destroyed = false
        instanceRef = WeakReference(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.registerOnSharedPreferenceChangeListener(this)
        setRunningFlag(true)
        updateOverlays()
    }

    override fun onInterrupt() {
        // Required method by AccessibilityService
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Required abstract method but not used for gesture operations
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "onDestroy")
        destroyed = true
        instanceRef = null
        setRunningFlag(false)
        if (::prefs.isInitialized) {
            prefs.unregisterOnSharedPreferenceChangeListener(this)
        }
        mainHandler.removeCallbacks(rebuildRunnable)
        removeOverlays()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        Log.d(TAG, "onTaskRemoved; re-asserting overlays")
        if (!destroyed) updateOverlays()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (destroyed) return
        // Redraw overlays on configuration or orientation change
        updateOverlays()
    }

    private fun setRunningFlag(running: Boolean) {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SERVICE_RUNNING, running)
            .apply()
    }

    private fun updateOverlays() {
        if (destroyed || !::prefs.isInitialized) return
        removeOverlays()
        addOverlays()
    }

    private fun addOverlays() {
        if (!::prefs.isInitialized) return
        val wm = windowManager ?: return

        val density = resources.displayMetrics.density
        val sensitivity = prefs.getInt("gesture_sensitivity", 40)
        val haptics = prefs.getBoolean("haptics_enabled", true)
        val visualFeedback = prefs.getBoolean("visual_feedback_enabled", true)
        val gestureColor = prefs.getInt("gesture_color", android.graphics.Color.parseColor("#B06650A4"))
        val edgeHeightPercent = prefs.getInt("side_edge_height", 70)
        val edgeHeight = (resources.displayMetrics.heightPixels * (edgeHeightPercent / 100f)).toInt()

        val edges = listOf(
            Triple(GestureOverlayView.Edge.LEFT, "left_edge_enabled", "left_edge_thickness"),
            Triple(GestureOverlayView.Edge.RIGHT, "right_edge_enabled", "right_edge_thickness"),
            Triple(GestureOverlayView.Edge.BOTTOM, "bottom_edge_enabled", "bottom_edge_thickness")
        )

        for ((edge, enabledKey, thicknessKey) in edges) {
            if (!prefs.getBoolean(enabledKey, true)) continue
            val thickness = prefs.getInt(thicknessKey, 15)
            addOverlay(wm, edge, thickness, sensitivity, haptics, visualFeedback, gestureColor, edgeHeight, density)
        }
    }

    private fun addOverlay(
        wm: WindowManager,
        edge: GestureOverlayView.Edge,
        thicknessDp: Int,
        sensitivity: Int,
        haptics: Boolean,
        visualFeedback: Boolean,
        gestureColor: Int,
        edgeHeight: Int,
        density: Float
    ) {
        val view = GestureOverlayView(this, edge) { action -> performGlobalAction(action) }
        view.gestureSensitivityDp = sensitivity
        view.hapticsEnabled = haptics
        view.visualFeedbackEnabled = visualFeedback
        view.thicknessPx = (thicknessDp * density).toInt()
        view.activeColor = gestureColor

        val params = WindowManager.LayoutParams().apply {
            type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            format = PixelFormat.TRANSLUCENT
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            gravity = when (edge) {
                GestureOverlayView.Edge.LEFT -> Gravity.LEFT or Gravity.TOP
                GestureOverlayView.Edge.RIGHT -> Gravity.RIGHT or Gravity.TOP
                GestureOverlayView.Edge.BOTTOM -> Gravity.BOTTOM or Gravity.LEFT
            }
            width = if (edge == GestureOverlayView.Edge.BOTTOM) WindowManager.LayoutParams.MATCH_PARENT else view.thicknessPx
            height = if (edge == GestureOverlayView.Edge.BOTTOM) view.thicknessPx else edgeHeight
            x = 0
            y = 0
        }
        view.windowLayoutParams = params
        try {
            wm.addView(view, params)
            overlays[edge] = view
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add $edge overlay", e)
        }
    }

    private fun removeOverlays() {
        val wm = windowManager ?: return
        for ((edge, view) in overlays) {
            try {
                wm.removeView(view)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to remove $edge overlay", e)
            }
        }
        overlays.clear()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key != null && key !in PREF_KEYS) return
        mainHandler.removeCallbacks(rebuildRunnable)
        mainHandler.postDelayed(rebuildRunnable, OVERLAY_REBUILD_DEBOUNCE_MS)
    }
}
