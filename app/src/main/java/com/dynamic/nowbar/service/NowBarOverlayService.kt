package com.dynamic.nowbar.service

import android.animation.ValueAnimator
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import androidx.core.app.NotificationCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.dynamic.nowbar.NowBarApplication
import com.dynamic.nowbar.R
import com.dynamic.nowbar.service.NowBarNotificationService.MediaPlaybackState
import com.dynamic.nowbar.service.NowBarNotificationService.NowBarNotification
import com.dynamic.nowbar.ui.NowBarView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Foreground service that manages the floating Now Bar overlay window.
 * Displays notifications as an interactive floating capsule on top of all apps and lock screen.
 */
class NowBarOverlayService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private var windowManager: WindowManager? = null
    private var nowBarView: NowBarView? = null
    private var overlayContainer: View? = null

    private val notifications = mutableListOf<NowBarNotification>()
    private var currentNotificationIndex = 0
    private var isExpanded = false

    // Auto-hide timer
    private var hideTimerRunnable: Runnable? = null
    private val autoHideDelay = 10000L // 10 seconds

    // Touch handling
    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var isDragging = false
    private val touchSlop = 15f // pixels

    // Screen dimensions
    private var screenWidth = 0
    private var screenHeight = 0

    // Overlay position state
    private var isOnLockScreen = false

    private val layoutParams: WindowManager.LayoutParams
        get() = WindowManager.LayoutParams().apply {
            type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_SYSTEM_ALERT
            }
            format = PixelFormat.TRANSLUCENT
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

            // Dynamic positioning based on lock screen state
            if (isOnLockScreen) {
                // Center bottom on lock screen
                gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
                width = WindowManager.LayoutParams.MATCH_PARENT
                height = WindowManager.LayoutParams.WRAP_CONTENT
                x = 0
                y = resources.getDimensionPixelSize(R.dimen.lock_screen_bottom_margin)
            } else {
                // Compact floating mode for home screen/apps
                gravity = Gravity.TOP or Gravity.START
                width = WindowManager.LayoutParams.WRAP_CONTENT
                height = WindowManager.LayoutParams.WRAP_CONTENT
                x = (screenWidth - resources.getDimensionPixelSize(R.dimen.now_bar_compact_width)) / 2
                y = resources.getDimensionPixelSize(R.dimen.now_bar_status_bar_margin)
            }

            windowAnimations = android.R.style.Animation_Dialog
        }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Overlay service created")

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        // Get screen dimensions
        val display = windowManager?.defaultDisplay
        val size = Point()
        display?.getRealSize(size)
        screenWidth = size.x
        screenHeight = size.y

        // Register broadcast receivers
        val filter = IntentFilter().apply {
            addAction(NowBarNotification.ACTION_NOTIFICATION_POSTED)
            addAction(NowBarNotification.ACTION_NOTIFICATION_REMOVED)
            addAction(MediaPlaybackState.ACTION_MEDIA_UPDATE)
        }
        LocalBroadcastManager.getInstance(this).registerReceiver(notificationReceiver, filter)

        // Register screen state receiver
        val screenFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenStateReceiver, screenFilter)
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "Overlay service destroyed")

        serviceScope.cancel()
        removeOverlay()
        hideTimerRunnable?.let { handler.removeCallbacks(it) }

        LocalBroadcastManager.getInstance(this).unregisterReceiver(notificationReceiver)
        unregisterReceiver(screenStateReceiver)

        isRunning = false
        sendServiceStatusBroadcast()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "Overlay service started")

        // Start as foreground service
        startForeground(NOTIFICATION_ID, createForegroundNotification())

        isRunning = true
        sendServiceStatusBroadcast()

        return START_STICKY
    }

    /**
     * Creates the foreground notification required for the service.
     */
    private fun createForegroundNotification(): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, com.dynamic.nowbar.MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NowBarApplication.CHANNEL_ID)
            .setContentTitle("Dynamic Now Bar")
            .setContentText("Monitoring notifications")
            .setSmallIcon(R.drawable.ic_now_bar)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    /**
     * Initialize and add the overlay view to the window manager.
     */
    private fun initOverlay() {
        if (overlayContainer != null) return

        val inflater = LayoutInflater.from(this)
        val container = inflater.inflate(R.layout.now_bar_overlay, null)
        overlayContainer = container

        // Initialize the custom Now Bar view
        val nowBar = container.findViewById<NowBarView>(R.id.nowBarView)
        nowBarView = nowBar

        // Setup touch handling
        setupTouchHandling(container)

        // Setup callbacks
        nowBar.onExpandCallback = { expandNowBar() }
        nowBar.onCollapseCallback = { collapseNowBar() }
        nowBar.onDismissCallback = { dismissCurrentNotification() }
        nowBar.onPlayPauseCallback = { sendMediaControl(NowBarNotificationService.ACTION_PLAY_PAUSE) }
        nowBar.onSkipNextCallback = { sendMediaControl(NowBarNotificationService.ACTION_SKIP_NEXT) }
        nowBar.onSkipPreviousCallback = { sendMediaControl(NowBarNotificationService.ACTION_SKIP_PREVIOUS) }

        try {
            windowManager?.addView(container, layoutParams)
            animateEntry()
        } catch (e: Exception) {
            Log.e(TAG, "Error adding overlay view", e)
        }
    }

    /**
     * Remove the overlay view from the window manager.
     */
    private fun removeOverlay() {
        try {
            overlayContainer?.let {
                windowManager?.removeView(it)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error removing overlay view", e)
        }
        overlayContainer = null
        nowBarView = null
    }

    /**
     * Setup touch handling for drag, swipe, and tap gestures.
     */
    private fun setupTouchHandling(view: View) {
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = layoutParams.x
                    initialY = layoutParams.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    cancelHideTimer()
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val deltaX = event.rawX - initialTouchX
                    val deltaY = event.rawY - initialTouchY

                    if (!isDragging && (Math.abs(deltaX) > touchSlop || Math.abs(deltaY) > touchSlop)) {
                        isDragging = true
                    }

                    if (isDragging && !isOnLockScreen) {
                        // Allow dragging in compact mode
                        val newX = (initialX + deltaX).toInt()
                        val newY = (initialY + deltaY).toInt()

                        // Clamp to screen bounds
                        val clampedX = newX.coerceIn(0, screenWidth - view.width)
                        val clampedY = newY.coerceIn(0, screenHeight - view.height)

                        try {
                            val params = view.layoutParams as WindowManager.LayoutParams
                            params.x = clampedX
                            params.y = clampedY
                            windowManager?.updateViewLayout(view, params)
                        } catch (e: Exception) {
                            Log.e(TAG, "Error updating view layout", e)
                        }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    val deltaX = event.rawX - initialTouchX
                    val deltaY = event.rawY - initialTouchY

                    if (!isDragging) {
                        // Single tap
                        if (isExpanded) {
                            collapseNowBar()
                        } else {
                            expandNowBar()
                        }
                    } else {
                        // Handle swipe gestures
                        handleSwipeGesture(deltaX, deltaY)

                        // Snap to nearest edge in compact mode
                        if (!isOnLockScreen) {
                            snapToEdge()
                        }
                    }

                    startHideTimer()
                    true
                }

                else -> false
            }
        }
    }

    /**
     * Handle horizontal and vertical swipe gestures.
     */
    private fun handleSwipeGesture(deltaX: Float, deltaY: Float) {
        val absX = Math.abs(deltaX)
        val absY = Math.abs(deltaY)

        if (absX > absY && absX > 100f) {
            // Horizontal swipe - dismiss notification
            if (deltaX > 0) {
                animateSwipeAndDismiss(1f)
            } else {
                animateSwipeAndDismiss(-1f)
            }
        } else if (absY > absX && absY > 80f) {
            // Vertical swipe - cycle through notifications
            if (deltaY < 0) {
                // Swipe up - show previous notification
                showPreviousNotification()
            } else {
                // Swipe down - show next notification
                showNextNotification()
            }
        }
    }

    /**
     * Snap the floating bar to the nearest screen edge.
     */
    private fun snapToEdge() {
        val view = overlayContainer ?: return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return

        val centerX = params.x + view.width / 2
        val targetX = if (centerX > screenWidth / 2) {
            screenWidth - view.width - resources.getDimensionPixelSize(R.dimen.now_bar_edge_margin)
        } else {
            resources.getDimensionPixelSize(R.dimen.now_bar_edge_margin)
        }

        ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 300
            interpolator = OvershootInterpolator(1.2f)
            addUpdateListener {
                try {
                    params.x = it.animatedValue as Int
                    windowManager?.updateViewLayout(view, params)
                } catch (e: Exception) {
                    Log.e(TAG, "Error during snap animation", e)
                }
            }
            start()
        }
    }

    /**
     * Expand the Now Bar to show full notification details.
     */
    private fun expandNowBar() {
        if (isExpanded) return
        isExpanded = true
        nowBarView?.expand()
        cancelHideTimer()
    }

    /**
     * Collapse the Now Bar to its compact form.
     */
    private fun collapseNowBar() {
        if (!isExpanded) return
        isExpanded = false
        nowBarView?.collapse()
        startHideTimer()
    }

    /**
     * Animate entry with spring effect from below.
     */
    private fun animateEntry() {
        val view = overlayContainer ?: return
        view.translationY = 200f
        view.alpha = 0f
        view.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(500)
            .setInterpolator(OvershootInterpolator(1.5f))
            .start()
    }

    /**
     * Animate the bar swiping away and dismissing.
     */
    private fun animateSwipeAndDismiss(direction: Float) {
        val view = overlayContainer ?: return
        view.animate()
            .translationX(direction * screenWidth)
            .alpha(0f)
            .setDuration(250)
            .withEndAction {
                dismissCurrentNotification()
                view.translationX = 0f
            }
            .start()
    }

    /**
     * Dismiss the currently displayed notification.
     */
    private fun dismissCurrentNotification() {
        if (notifications.isEmpty()) return

        val notification = notifications.removeAt(currentNotificationIndex)
        currentNotificationIndex = currentNotificationIndex.coerceIn(0, (notifications.size - 1).coerceAtLeast(0))

        // Cancel the system notification if possible
        try {
            cancelNotification(notification.key)
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot cancel notification - may need additional permissions")
        }

        if (notifications.isEmpty()) {
            hideNowBar()
        } else {
            updateNowBarDisplay()
        }
    }

    /**
     * Show the next notification in the stack.
     */
    private fun showNextNotification() {
        if (notifications.size <= 1) return
        currentNotificationIndex = (currentNotificationIndex + 1) % notifications.size
        animateNotificationSwitch(direction = 1)
    }

    /**
     * Show the previous notification in the stack.
     */
    private fun showPreviousNotification() {
        if (notifications.size <= 1) return
        currentNotificationIndex = if (currentNotificationIndex > 0) {
            currentNotificationIndex - 1
        } else {
            notifications.size - 1
        }
        animateNotificationSwitch(direction = -1)
    }

    /**
     * Animate switching between notifications with a slide effect.
     */
    private fun animateNotificationSwitch(direction: Int) {
        val view = nowBarView ?: return
        view.animate()
            .translationX(-direction * 100f)
            .alpha(0.3f)
            .setDuration(150)
            .withEndAction {
                updateNowBarDisplay()
                view.translationX = direction * 100f
                view.animate()
                    .translationX(0f)
                    .alpha(1f)
                    .setDuration(150)
                    .start()
            }
            .start()
    }

    /**
     * Add a new notification and display it.
     */
    private fun addNotification(notification: NowBarNotification) {
        // Remove existing notification with same key
        notifications.removeAll { it.key == notification.key }
        notifications.add(0, notification)
        currentNotificationIndex = 0

        updateNowBarDisplay()
        showNowBar()
    }

    /**
     * Remove a notification from the display.
     */
    private fun removeNotification(notification: NowBarNotification) {
        val index = notifications.indexOfFirst { it.key == notification.key }
        if (index != -1) {
            notifications.removeAt(index)
            if (index <= currentNotificationIndex && currentNotificationIndex > 0) {
                currentNotificationIndex--
            }

            if (notifications.isEmpty()) {
                hideNowBar()
            } else {
                currentNotificationIndex = currentNotificationIndex.coerceIn(0, notifications.size - 1)
                updateNowBarDisplay()
            }
        }
    }

    /**
     * Update the Now Bar view with current notification data.
     */
    private fun updateNowBarDisplay() {
        val notification = notifications.getOrNull(currentNotificationIndex) ?: return
        nowBarView?.setNotification(notification)
    }

    /**
     * Show the Now Bar overlay.
     */
    private fun showNowBar() {
        if (overlayContainer == null) {
            initOverlay()
        } else {
            overlayContainer?.visibility = View.VISIBLE
            animateEntry()
        }
        startHideTimer()
    }

    /**
     * Hide the Now Bar overlay.
     */
    private fun hideNowBar() {
        val view = overlayContainer ?: return
        view.animate()
            .translationY(200f)
            .alpha(0f)
            .setDuration(300)
            .withEndAction {
                view.visibility = View.GONE
            }
            .start()
    }

    /**
     * Start the auto-hide timer.
     */
    private fun startHideTimer() {
        cancelHideTimer()
        if (isExpanded) return // Don't auto-hide when expanded

        hideTimerRunnable = Runnable {
            if (!isExpanded && notifications.isNotEmpty()) {
                hideNowBar()
            }
        }
        handler.postDelayed(hideTimerRunnable!!, autoHideDelay)
    }

    /**
     * Cancel the auto-hide timer.
     */
    private fun cancelHideTimer() {
        hideTimerRunnable?.let { handler.removeCallbacks(it) }
        hideTimerRunnable = null
    }

    /**
     * Send a media control action to the notification service.
     */
    private fun sendMediaControl(action: String) {
        val intent = Intent(action)
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent)
    }

    /**
     * Send service status broadcast to the main activity.
     */
    private fun sendServiceStatusBroadcast() {
        val intent = Intent(ACTION_SERVICE_STATUS).apply {
            putExtra(EXTRA_IS_RUNNING, isRunning)
        }
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent)
    }

    // ==================== Broadcast Receivers ====================

    /**
     * Receiver for notification events from the NotificationListenerService.
     */
    private val notificationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                NowBarNotification.ACTION_NOTIFICATION_POSTED -> {
                    val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(
                            NowBarNotification.EXTRA_NOW_BAR_NOTIFICATION,
                            NowBarNotification::class.java
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(NowBarNotification.EXTRA_NOW_BAR_NOTIFICATION) as? NowBarNotification
                    }
                    notification?.let { addNotification(it) }
                }

                NowBarNotification.ACTION_NOTIFICATION_REMOVED -> {
                    val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(
                            NowBarNotification.EXTRA_NOW_BAR_NOTIFICATION,
                            NowBarNotification::class.java
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(NowBarNotification.EXTRA_NOW_BAR_NOTIFICATION) as? NowBarNotification
                    }
                    notification?.let { removeNotification(it) }
                }

                MediaPlaybackState.ACTION_MEDIA_UPDATE -> {
                    val state = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(
                            MediaPlaybackState.EXTRA_MEDIA_STATE,
                            MediaPlaybackState::class.java
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(MediaPlaybackState.EXTRA_MEDIA_STATE) as? MediaPlaybackState
                    }
                    state?.let { nowBarView?.setMediaState(it) }
                }
            }
        }
    }

    /**
     * Receiver for screen state changes to adjust Now Bar position.
     */
    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isOnLockScreen = true
                    // Reposition to lock screen position
                    repositionOverlay()
                }

                Intent.ACTION_USER_PRESENT -> {
                    isOnLockScreen = false
                    // Reposition to home screen position
                    repositionOverlay()
                }
            }
        }
    }

    /**
     * Reposition the overlay based on current state (lock screen vs home).
     */
    private fun repositionOverlay() {
        val view = overlayContainer ?: return
        try {
            windowManager?.updateViewLayout(view, layoutParams)
        } catch (e: Exception) {
            Log.e(TAG, "Error repositioning overlay", e)
        }
    }

    companion object {
        private const val TAG = "NowBarOverlayService"
        private const val NOTIFICATION_ID = 1001

        var isRunning = false
            private set

        const val ACTION_SERVICE_STATUS = "com.dynamic.nowbar.action.SERVICE_STATUS"
        const val EXTRA_IS_RUNNING = "extra_is_running"
    }
}
