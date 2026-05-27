package com.dynamic.nowbar.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * BroadcastReceiver that automatically starts the Now Bar overlay service
 * after the device finishes booting.
 * Requires RECEIVE_BOOT_COMPLETED permission.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Log.d(TAG, "Boot completed - checking if Now Bar should start")

            // Check if overlay permission is granted before starting
            if (!Settings.canDrawOverlays(context)) {
                Log.w(TAG, "Overlay permission not granted, skipping auto-start")
                return
            }

            // Start the overlay service
            val serviceIntent = Intent(context, NowBarOverlayService::class.java)

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
                Log.d(TAG, "Now Bar overlay service started after boot")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start Now Bar service after boot", e)
            }
        }
    }

    companion object {
        private const val TAG = "BootReceiver"
    }
}
