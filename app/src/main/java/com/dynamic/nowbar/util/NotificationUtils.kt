package com.dynamic.nowbar.util

import android.app.Notification
import android.os.Bundle
import android.util.Log

/**
 * Utility class for notification-related helper functions.
 * Provides methods to detect media notifications and extract metadata.
 */
object NotificationUtils {

    private const val TAG = "NotificationUtils"

    // Common media player package names
    private val MEDIA_PACKAGES = setOf(
        "com.spotify.music",
        "com.google.android.apps.youtube.music",
        "com.apple.android.music",
        "com.amazon.mp3",
        "com.deezer.android",
        "com.soundcloud.android",
        "com.tencent.qqmusic",
        "com.netease.cloudmusic",
        "com.samsung.android.app.music.chn",
        "com.samsung.android.app.music",
        "com.android.chrome",
        "org.mozilla.firefox",
        "com.google.android.youtube",
        "com.vanced.android.youtube",
        "com.kugoogler.android.apps.youtube.music",
        "com.pandora.android",
        "com.tidal.android",
        "com.aspiro.tidal",
        "com.bandcamp.android",
        "com.jio.media.jiobeats",
        "com.gaana",
        "com.bsbportal.music",
        "com.neowizinternet.game.groove",
        "in.mohalla.videoplayer",
        "com.google.android.apps.podcasts",
        "com.streema.simpleradio",
        "com.iheart.radio",
        "com.slacker.radio",
        "com.jango.radio",
        "com.accuweather.android",
        "com.sec.android.app.music"
    )

    // Media notification template styles
    private val MEDIA_TEMPLATE_STYLES = setOf(
        "android.app.notification.media",
        "android.app.notification.media_template",
        "android.app.notification.decimal",
        "android.app.notification.bigPicture"
    )

    // Media-specific extra keys
    private val MEDIA_EXTRA_KEYS = listOf(
        Notification.EXTRA_MEDIA_SESSION,
        "android.mediaSession",
        "android.mediaSession.token"
    )

    /**
     * Check if a notification is a media/playback notification.
     * Detects by package name, template style, or media session extras.
     */
    fun isMediaNotification(packageName: String, extras: Bundle): Boolean {
        // Check by known media package names
        if (MEDIA_PACKAGES.contains(packageName)) {
            return true
        }

        // Check by media session extra
        for (key in MEDIA_EXTRA_KEYS) {
            if (extras.containsKey(key)) {
                return true
            }
        }

        // Check by template style
        val template = extras.getString(Notification.EXTRA_TEMPLATE)
        if (template != null && MEDIA_TEMPLATE_STYLES.any { template.contains(it) }) {
            return true
        }

        // Check for media-specific actions
        val actions = if (extras.containsKey(Notification.EXTRA_ACTIONS)) {
            @Suppress("DEPRECATION")
            extras.getParcelableArray(Notification.EXTRA_ACTIONS)
        } else null

        if (actions != null) {
            // Media notifications typically have play/pause actions
            return true
        }

        return false
    }

    /**
     * Get a sanitized content string from notification extras.
     */
    fun getContentText(extras: Bundle): String {
        // Try different keys for content text
        val candidates = listOf(
            Notification.EXTRA_TEXT,
            Notification.EXTRA_BIG_TEXT,
            Notification.EXTRA_SUMMARY_TEXT,
            "android.text",
            "android.bigText"
        )

        for (key in candidates) {
            val text = extras.getCharSequence(key)?.toString()
            if (!text.isNullOrBlank()) {
                return text
            }
        }

        return ""
    }

    /**
     * Get the title from notification extras.
     */
    fun getTitle(extras: Bundle, fallback: String = "Notification"): String {
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: extras.getString(Notification.EXTRA_TITLE)
            ?: extras.getString("android.title")

        return title ?: fallback
    }

    /**
     * Truncate text to a maximum length with ellipsis.
     */
    fun truncateText(text: String, maxLength: Int): String {
        return if (text.length > maxLength) {
            text.substring(0, maxLength - 3) + "..."
        } else {
            text
        }
    }

    /**
     * Check if a notification should be ignored (system notifications, etc.).
     */
    fun shouldIgnoreNotification(packageName: String): Boolean {
        // List of packages to ignore
        val ignoredPackages = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.google.android.gms",
            "com.google.android.packageinstaller"
        )

        return ignoredPackages.contains(packageName)
    }
}
