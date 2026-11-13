package me.nxtcoder17.fsg.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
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

        var isRunning = false
            private set

        private var instanceRef: WeakReference<GestureAccessibilityService>? = null

        /** Turns the service off using the platform API instead of editing secure settings. */
        fun requestDisable(): Boolean {
            val service = instanceRef?.get() ?: return false
            return try {
                service.disableSelf()
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private var windowManager: WindowManager? = null
    private var leftOverlay: GestureOverlayView? = null
    private var rightOverlay: GestureOverlayView? = null
    private var bottomOverlay: GestureOverlayView? = null

    private lateinit var prefs: SharedPreferences
    private var overlaysAdded = false
    private var destroyed = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.d(TAG, "onServiceConnected")
        isRunning = true
        destroyed = false
        instanceRef = WeakReference(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences("fsg_settings", Context.MODE_PRIVATE)
        prefs.registerOnSharedPreferenceChangeListener(this)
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
        isRunning = false
        instanceRef = null
        if (::prefs.isInitialized) {
            prefs.unregisterOnSharedPreferenceChangeListener(this)
        }
        removeOverlays()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (destroyed) return
        // Redraw overlays on configuration or orientation change
        updateOverlays()
    }

    private fun updateOverlays() {
        if (destroyed || !::prefs.isInitialized) return
        removeOverlays()
        addOverlays()
    }

    private fun addOverlays() {
        if (overlaysAdded) return
        if (!::prefs.isInitialized) return
        val wm = windowManager ?: return

        val leftEnabled = prefs.getBoolean("left_edge_enabled", true)
        val rightEnabled = prefs.getBoolean("right_edge_enabled", true)
        val bottomEnabled = prefs.getBoolean("bottom_edge_enabled", true)

        val leftThickness = prefs.getInt("left_edge_thickness", 15)
        val rightThickness = prefs.getInt("right_edge_thickness", 15)
        val bottomThickness = prefs.getInt("bottom_edge_thickness", 15)

        val sensitivity = prefs.getInt("gesture_sensitivity", 40)
        val haptics = prefs.getBoolean("haptics_enabled", true)
        val visualFeedback = prefs.getBoolean("visual_feedback_enabled", true)

        val density = resources.displayMetrics.density

        val defaultColor = android.graphics.Color.parseColor("#B06650A4")
        val gestureColor = prefs.getInt("gesture_color", defaultColor)

        val edgeHeightPercent = prefs.getInt("side_edge_height", 70)
        val edgeHeight = (resources.displayMetrics.heightPixels * (edgeHeightPercent / 100f)).toInt()

        if (leftEnabled) {
            val view = GestureOverlayView(this, GestureOverlayView.Edge.LEFT) { action ->
                performGlobalAction(action)
            }
            view.gestureSensitivityDp = sensitivity
            view.hapticsEnabled = haptics
            view.visualFeedbackEnabled = visualFeedback
            view.thicknessPx = (leftThickness * density).toInt()
            view.activeColor = gestureColor

            val params = WindowManager.LayoutParams().apply {
                type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                format = PixelFormat.TRANSLUCENT
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                gravity = Gravity.LEFT or Gravity.TOP
                width = view.thicknessPx
                height = edgeHeight
                x = 0
                y = 0
            }
            view.windowLayoutParams = params
            try {
                wm.addView(view, params)
                leftOverlay = view
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        if (rightEnabled) {
            val view = GestureOverlayView(this, GestureOverlayView.Edge.RIGHT) { action ->
                performGlobalAction(action)
            }
            view.gestureSensitivityDp = sensitivity
            view.hapticsEnabled = haptics
            view.visualFeedbackEnabled = visualFeedback
            view.thicknessPx = (rightThickness * density).toInt()
            view.activeColor = gestureColor

            val params = WindowManager.LayoutParams().apply {
                type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                format = PixelFormat.TRANSLUCENT
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                gravity = Gravity.RIGHT or Gravity.TOP
                width = view.thicknessPx
                height = edgeHeight
                x = 0
                y = 0
            }
            view.windowLayoutParams = params
            try {
                wm.addView(view, params)
                rightOverlay = view
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        if (bottomEnabled) {
            val view = GestureOverlayView(this, GestureOverlayView.Edge.BOTTOM) { action ->
                performGlobalAction(action)
            }
            view.gestureSensitivityDp = sensitivity
            view.hapticsEnabled = haptics
            view.visualFeedbackEnabled = visualFeedback
            view.thicknessPx = (bottomThickness * density).toInt()
            view.activeColor = gestureColor

            val params = WindowManager.LayoutParams().apply {
                type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                format = PixelFormat.TRANSLUCENT
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                gravity = Gravity.BOTTOM or Gravity.LEFT
                width = WindowManager.LayoutParams.MATCH_PARENT
                height = view.thicknessPx
                x = 0
                y = 0
            }
            view.windowLayoutParams = params
            try {
                wm.addView(view, params)
                bottomOverlay = view
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        overlaysAdded = true
    }

    private fun removeOverlays() {
        if (!overlaysAdded) return
        val wm = windowManager ?: return
        
        leftOverlay?.let {
            try {
                wm.removeView(it)
            } catch (e: Exception) {
                // Ignore removal issues
            }
            leftOverlay = null
        }
        
        rightOverlay?.let {
            try {
                wm.removeView(it)
            } catch (e: Exception) {
                // Ignore removal issues
            }
            rightOverlay = null
        }
        bottomOverlay?.let {
            try {
                wm.removeView(it)
            } catch (e: Exception) {
                // Ignore removal issues
            }
            bottomOverlay = null
        }
        overlaysAdded = false
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        Handler(Looper.getMainLooper()).post {
            updateOverlays()
        }
    }

}
