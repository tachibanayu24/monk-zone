package com.tachibanayu24.monkzone.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import timber.log.Timber

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Timber.d("Boot completed, accessibility service will auto-start if enabled")
            // AccessibilityService is managed by the system and will auto-start
            // if it's enabled in accessibility settings
        }
    }
}
