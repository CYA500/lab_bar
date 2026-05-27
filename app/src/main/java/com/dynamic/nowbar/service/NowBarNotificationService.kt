package com.dynamic.nowbar.service

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.dynamic.nowbar.util.NotificationUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Notification listener service that captures all incoming notifications
 * and forwards them to the Now Bar overlay service.
 * Also monitors media sessions for playback state changes.
 */
class NowBarNotificationService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var mediaSessionManager: MediaSessionManager? = null
    private var activeMediaController: MediaController? = null

    private val mediaCallbacks = mutableMapOf<MediaSession.Token, MediaController.Callback>()

    /**
     * Data class representing a captured notification for the Now Bar.
     */
    data class NowBarNotification(
        val key: String,
        val packageName: String,
        val appName: String,
        val title: String,
        val content: String,
        val icon: Bitmap?,
        val largeIcon: Bitmap?,
        val timestamp: Long,
        val isMediaNotification: Boolean,
        val mediaSessionToken: MediaSession.Token? = null,
        val pendingIntent: PendingIntent? = null,
        val actions: List<Notification.Action> = emptyList()
    ) {
        companion object {
            const val EXTRA_NOW_BAR_NOTIFICATION = "extra_now_bar_notification"
            const val ACTION_NOTIFICATION_POSTED = "action_notification_posted"
            const val ACTION_NOTIFICATION_REMOVED = "action_notification_removed"
        }
    }

    /**
     * Data class representing media playback state.
     */
    data class MediaPlaybackState(
        val isPlaying: Boolean,
        val title: String?,
        val artist: String?,
        val albumArt: Bitmap?,
        val duration: Long,
        val position: Long
    ) {
        companion object {
            const val ACTION_MEDIA_UPDATE = "action_media_update"
            const val EXTRA_MEDIA_STATE = "extra_media_state"
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Notification service created")
        setupMediaSessionListener()

        // Register a receiver for media control actions from the overlay
        val filter = IntentFilter().apply {
            addAction(ACTION_PLAY_PAUSE)
            addAction(ACTION_SKIP_NEXT)
            addAction(ACTION_SKIP_PREVIOUS)
        }
        LocalBroadcastManager.getInstance(this).registerReceiver(mediaControlReceiver, filter)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        LocalBroadcastManager.getInstance(this).unregisterReceiver(mediaControlReceiver)
        activeMediaController?.unregisterCallback(mediaCallback)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d(TAG, "Notification listener connected")

        // Process all existing active notifications
        serviceScope.launch {
            val activeNotifications = activeNotifications
            activeNotifications?.forEach { sbn ->
                processNotification(sbn)
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        super.onNotificationPosted(sbn)
        Log.d(TAG, "Notification posted: ${sbn.packageName} - ${sbn.notification.tickerText}")

        // Skip our own notifications
        if (sbn.packageName == packageName) return

        serviceScope.launch {
            val notification = extractNotificationData(sbn)
            if (notification != null) {
                sendNotificationBroadcast(NowBarNotification.ACTION_NOTIFICATION_POSTED, notification)

                // Check if this is a media notification and track its session
                if (notification.isMediaNotification && notification.mediaSessionToken != null) {
                    attachToMediaSession(notification.mediaSessionToken)
                }
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        super.onNotificationRemoved(sbn)
        Log.d(TAG, "Notification removed: ${sbn.packageName}")

        if (sbn.packageName == packageName) return

        val notification = NowBarNotification(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = getAppName(sbn.packageName),
            title = "",
            content = "",
            icon = null,
            largeIcon = null,
            timestamp = sbn.postTime,
            isMediaNotification = false
        )

        sendNotificationBroadcast(NowBarNotification.ACTION_NOTIFICATION_REMOVED, notification)
    }

    /**
     * Extracts relevant data from a StatusBarNotification into a NowBarNotification.
     */
    private suspend fun extractNotificationData(sbn: StatusBarNotification): NowBarNotification? {
        return withContext(Dispatchers.Default) {
            try {
                val notification = sbn.notification
                val extras = notification.extras

                val packageName = sbn.packageName
                val appName = getAppName(packageName)

                // Extract title
                val title = extras.getString(Notification.EXTRA_TITLE)
                    ?: extras.getCharSequence(Notification.EXTRA_TITLE)
                        ?.toString()
                    ?: appName

                // Extract content text
                val content = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
                    ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
                    ?: ""

                // Extract icons
                val smallIcon = getAppIcon(packageName)
                val largeIcon = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    extras.getParcelable(Notification.EXTRA_LARGE_ICON, Bitmap::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    extras.getParcelable(Notification.EXTRA_LARGE_ICON) as? Bitmap
                } ?: notification.getLargeIcon()?.loadDrawable(this@NowBarNotificationService)?.toBitmap()

                // Check for media session
                val mediaSessionToken = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    extras.getParcelable(Notification.EXTRA_MEDIA_SESSION) as? MediaSession.Token
                }

                val isMediaNotification = mediaSessionToken != null ||
                        NotificationUtils.isMediaNotification(packageName, extras)

                // Extract actions
                val actions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                    notification.actions?.toList() ?: emptyList()
                } else {
                    emptyList()
                }

                NowBarNotification(
                    key = sbn.key,
                    packageName = packageName,
                    appName = appName,
                    title = title,
                    content = content,
                    icon = smallIcon,
                    largeIcon = largeIcon,
                    timestamp = sbn.postTime,
                    isMediaNotification = isMediaNotification,
                    mediaSessionToken = mediaSessionToken,
                    pendingIntent = notification.contentIntent,
                    actions = actions
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error extracting notification data", e)
                null
            }
        }
    }

    /**
     * Process an existing notification on service connection.
     */
    private suspend fun processNotification(sbn: StatusBarNotification) {
        val notification = extractNotificationData(sbn) ?: return
        sendNotificationBroadcast(NowBarNotification.ACTION_NOTIFICATION_POSTED, notification)
    }

    /**
     * Send a broadcast to the overlay service with notification data.
     */
    private fun sendNotificationBroadcast(action: String, notification: NowBarNotification) {
        try {
            val intent = Intent(action).apply {
                putExtra(NowBarNotification.EXTRA_NOW_BAR_NOTIFICATION, notification)
            }
            LocalBroadcastManager.getInstance(this).sendBroadcast(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error sending notification broadcast", e)
        }
    }

    /**
     * Get the application name from its package name.
     */
    private fun getAppName(packageName: String): String {
        return try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            packageName
        }
    }

    /**
     * Get the application icon as a Bitmap.
     */
    private fun getAppIcon(packageName: String): Bitmap? {
        return try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            val drawable = packageManager.getApplicationIcon(appInfo)
            drawable.toBitmap()
        } catch (e: Exception) {
            Log.e(TAG, "Error getting app icon for $packageName", e)
            null
        }
    }

    // ==================== Media Session Handling ====================

    private fun setupMediaSessionListener() {
        mediaSessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager

        mediaSessionManager?.addOnActiveSessionsChangedListener(
            { controllers ->
                handleActiveSessionsChanged(controllers ?: emptyList())
            },
            ComponentName(this, NowBarNotificationService::class.java)
        )
    }

    private fun handleActiveSessionsChanged(controllers: List<MediaController>) {
        Log.d(TAG, "Active media sessions changed: ${controllers.size} controllers")

        // Clean up old callbacks
        mediaCallbacks.forEach { (_, callback) ->
            try {
                activeMediaController?.unregisterCallback(callback)
            } catch (_: Exception) {}
        }
        mediaCallbacks.clear()

        // Attach to the most recent active controller
        val newController = controllers.firstOrNull()
        if (newController != null) {
            activeMediaController = newController
            attachToMediaController(newController)
        }
    }

    private fun attachToMediaSession(token: MediaSession.Token) {
        try {
            val controller = MediaController(this, token)
            activeMediaController = controller
            attachToMediaController(controller)
        } catch (e: Exception) {
            Log.e(TAG, "Error attaching to media session", e)
        }
    }

    private fun attachToMediaController(controller: MediaController) {
        val callback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                sendMediaUpdate(controller)
            }

            override fun onMetadataChanged(metadata: MediaMetadata?) {
                sendMediaUpdate(controller)
            }
        }

        controller.registerCallback(callback)
        mediaCallbacks[controller.sessionToken] = callback

        // Send initial state
        sendMediaUpdate(controller)
    }

    private fun sendMediaUpdate(controller: MediaController) {
        val metadata = controller.metadata
        val playbackState = controller.playbackState

        val state = MediaPlaybackState(
            isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING,
            title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE),
            artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST),
            albumArt = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART),
            duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
            position = playbackState?.position ?: 0L
        )

        val intent = Intent(MediaPlaybackState.ACTION_MEDIA_UPDATE).apply {
            putExtra(MediaPlaybackState.EXTRA_MEDIA_STATE, state)
        }
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent)
    }

    /**
     * Receiver for media control actions from the overlay UI.
     */
    private val mediaControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PLAY_PAUSE -> togglePlayPause()
                ACTION_SKIP_NEXT -> skipToNext()
                ACTION_SKIP_PREVIOUS -> skipToPrevious()
            }
        }
    }

    private fun togglePlayPause() {
        val controller = activeMediaController ?: return
        val transportControls = controller.transportControls

        if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) {
            transportControls.pause()
        } else {
            transportControls.play()
        }
    }

    private fun skipToNext() {
        activeMediaController?.transportControls?.skipToNext()
    }

    private fun skipToPrevious() {
        activeMediaController?.transportControls?.skipToPrevious()
    }

    companion object {
        private const val TAG = "NowBarNotificationSvc"

        const val ACTION_PLAY_PAUSE = "com.dynamic.nowbar.action.PLAY_PAUSE"
        const val ACTION_SKIP_NEXT = "com.dynamic.nowbar.action.SKIP_NEXT"
        const val ACTION_SKIP_PREVIOUS = "com.dynamic.nowbar.action.SKIP_PREVIOUS"
    }
}
