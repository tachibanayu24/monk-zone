package com.tachibanayu24.monkzone.service

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import com.tachibanayu24.monkzone.R
import timber.log.Timber

class BlockOverlayManager(
    private val service: AccessibilityService
) {
    private var overlayView: View? = null
    private val windowManager: WindowManager =
        service.getSystemService(AccessibilityService.WINDOW_SERVICE) as WindowManager

    private val layoutParams = WindowManager.LayoutParams().apply {
        type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        format = PixelFormat.TRANSLUCENT
        flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_FULLSCREEN
        width = WindowManager.LayoutParams.MATCH_PARENT
        height = WindowManager.LayoutParams.MATCH_PARENT
        gravity = Gravity.CENTER
    }

    fun showOverlay() {
        if (overlayView != null) {
            Timber.d("Overlay already shown")
            return
        }

        try {
            overlayView = LayoutInflater.from(service).inflate(R.layout.overlay_block, null)

            // Set the hokori image
            overlayView?.findViewById<ImageView>(R.id.overlay_image)?.apply {
                setImageResource(R.drawable.hokori_overlay)
            }

            // Consume all touch events to block interaction
            overlayView?.setOnTouchListener { _, _ -> true }

            windowManager.addView(overlayView, layoutParams)
            Timber.d("Block overlay shown")
        } catch (e: Exception) {
            Timber.e(e, "Failed to show overlay")
        }
    }

    fun hideOverlay() {
        overlayView?.let { view ->
            try {
                windowManager.removeView(view)
                overlayView = null
                Timber.d("Block overlay hidden")
            } catch (e: Exception) {
                Timber.e(e, "Failed to hide overlay")
            }
        }
    }

    fun isOverlayShown(): Boolean = overlayView != null

    fun destroy() {
        hideOverlay()
    }
}
