package com.dynamic.nowbar.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.util.Log
import android.view.View
import android.view.animation.OvershootInterpolator
import androidx.core.graphics.withSave
import androidx.palette.graphics.Palette
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieDrawable
import com.dynamic.nowbar.R
import com.dynamic.nowbar.service.NowBarNotificationService.MediaPlaybackState
import com.dynamic.nowbar.service.NowBarNotificationService.NowBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * Custom view that renders the Now Bar capsule with dynamic colors,
 * blur effects, and animated transitions.
 * This is the core visual component of the overlay.
 */
class NowBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Callbacks
    var onExpandCallback: (() -> Unit)? = null
    var onCollapseCallback: (() -> Unit)? = null
    var onDismissCallback: (() -> Unit)? = null
    var onPlayPauseCallback: (() -> Unit)? = null
    var onSkipNextCallback: (() -> Unit)? = null
    var onSkipPreviousCallback: (() -> Unit)? = null

    // State
    private var isExpanded = false
    private var currentNotification: NowBarNotification? = null
    private var mediaState: MediaPlaybackState? = null
    private var dominantColor: Int = Color.parseColor("#1A1A2E")
    private var vibrantColor: Int = Color.parseColor("#E94560")

    // Paint objects
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        maskFilter = BlurMaskFilter(40f, BlurMaskFilter.Blur.NORMAL)
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.LEFT
    }
    private val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B3FFFFFF")
        textAlign = Paint.Align.LEFT
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    // Dimensions (will be calculated in onMeasure)
    private var compactWidth = 0f
    private var compactHeight = 0f
    private var expandedWidth = 0f
    private var expandedHeight = 0f
    private var currentWidth = 0f
    private var currentHeight = 0f
    private var cornerRadius = 0f
    private val iconSize = 48f
    private val padding = 16f
    private val expandedPadding = 24f

    // Animation
    private var expandAnimator: ValueAnimator? = null
    private val animationProgress: Float
        get() = (currentWidth - compactWidth) / (expandedWidth - compactWidth)

    // Bitmap caching
    private var appIconBitmap: Bitmap? = null
    private var albumArtBitmap: Bitmap? = null
    private var blurredBackground: Bitmap? = null

    // Layout
    private val capsuleRect = RectF()

    init {
        // Parse custom attributes if provided
        context.theme.obtainStyledAttributes(attrs, R.styleable.NowBarView, 0, 0).apply {
            try {
                cornerRadius = getDimension(R.styleable.NowBarView_cornerRadius, 60f)
            } finally {
                recycle()
            }
        }

        // Enable hardware layer for smooth animations
        setLayerType(LAYER_TYPE_HARDWARE, null)

        // Make clickable
        isClickable = true
        isFocusable = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)

        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)

        // Calculate dimensions based on available space
        compactWidth = min(width * 0.7f, 500f).coerceAtLeast(280f)
        compactHeight = 80f
        expandedWidth = min(width * 0.9f, 600f).coerceAtLeast(340f)
        expandedHeight = 200f

        if (currentWidth == 0f) {
            currentWidth = compactWidth
            currentHeight = compactHeight
        }

        setMeasuredDimension(
            MeasureSpec.makeMeasureSpec(currentWidth.toInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(currentHeight.toInt(), MeasureSpec.EXACTLY)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val width = currentWidth
        val height = currentHeight

        // Update capsule rect
        capsuleRect.set(0f, 0f, width, height)

        canvas.withSave {
            // Draw blurred shadow/glow
            drawGlow(this, width, height)

            // Draw main background
            drawBackground(this, width, height)

            // Draw content based on state
            if (isExpanded || animationProgress > 0.3f) {
                drawExpandedContent(this, width, height)
            } else {
                drawCompactContent(this, width, height)
            }

            // Draw edge glow with vibrant color
            drawEdgeGlow(this, width, height)
        }
    }

    /**
     * Draw the blurred glow effect behind the capsule.
     */
    private fun drawGlow(canvas: Canvas, width: Float, height: Float) {
        val glowAlpha = (80 * (1f - animationProgress)).toInt()
        blurPaint.color = Color.argb(glowAlpha, 0, 0, 0)
        canvas.drawRoundRect(
            capsuleRect.left + 8f,
            capsuleRect.top + 8f,
            capsuleRect.right - 8f,
            capsuleRect.bottom + 8f,
            cornerRadius,
            cornerRadius,
            blurPaint
        )
    }

    /**
     * Draw the main capsule background with glassmorphism effect.
     */
    private fun drawBackground(canvas: Canvas, width: Float, height: Float) {
        // Create gradient background
        val baseColor = if (isExpanded) {
            Color.argb(220, 20, 20, 35)
        } else {
            Color.argb(180, 15, 15, 30)
        }

        val gradient = LinearGradient(
            0f, 0f, width, height,
            Color.argb(200, 25, 25, 45),
            baseColor,
            Shader.TileMode.CLAMP
        )

        backgroundPaint.shader = gradient
        canvas.drawRoundRect(capsuleRect, cornerRadius, cornerRadius, backgroundPaint)

        // Draw semi-transparent overlay for depth
        backgroundPaint.shader = null
        backgroundPaint.color = Color.argb(40, 255, 255, 255)
        val topHighlight = RectF(
            capsuleRect.left + cornerRadius / 2,
            capsuleRect.top + 2f,
            capsuleRect.right - cornerRadius / 2,
            capsuleRect.top + height * 0.4f
        )
        canvas.drawRoundRect(topHighlight, cornerRadius / 2, cornerRadius / 2, backgroundPaint)
    }

    /**
     * Draw compact mode content - app icon and title.
     */
    private fun drawCompactContent(canvas: Canvas, width: Float, height: Float) {
        val iconLeft = padding + 8f
        val iconTop = (height - iconSize) / 2

        // Draw app icon
        appIconBitmap?.let { bitmap ->
            val iconRect = RectF(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
            canvas.drawRoundRect(iconRect, 12f, 12f, iconPaint)
            canvas.drawBitmap(bitmap, null, iconRect, iconPaint)
        }

        // Draw title text
        val title = currentNotification?.title ?: mediaState?.title ?: "Now Bar"
        val maxWidth = width - iconSize - padding * 3 - 60f
        textPaint.textSize = 16f

        val clippedTitle = if (textPaint.measureText(title) > maxWidth) {
            val ellipsis = "..."
            var end = title.length
            while (end > 0 && textPaint.measureText(title.substring(0, end) + ellipsis) > maxWidth) {
                end--
            }
            title.substring(0, end) + ellipsis
        } else {
            title
        }

        val textX = iconLeft + iconSize + 12f
        val textY = height / 2 + textPaint.textSize / 3
        canvas.drawText(clippedTitle, textX, textY, textPaint)

        // Draw media indicator if media is playing
        if (mediaState?.isPlaying == true) {
            subtitlePaint.textSize = 12f
            val subTextY = textY + 18f
            canvas.drawText("▶ Playing", textX, subTextY, subtitlePaint)
        }
    }

    /**
     * Draw expanded mode content with full details and controls.
     */
    private fun drawExpandedContent(canvas: Canvas, width: Float, height: Float) {
        val alpha = ((animationProgress - 0.3f) / 0.7f).coerceIn(0f, 1f)

        if (alpha <= 0) {
            // Fall back to compact if not expanded enough
            drawCompactContent(canvas, width, height)
            return
        }

        val contentPadding = expandedPadding
        val albumArtSize = 80f

        // Draw album art or app icon
        val iconLeft = contentPadding
        val iconTop = contentPadding + 10f

        if (albumArtBitmap != null) {
            // Draw album art with rounded corners
            val artRect = RectF(iconLeft, iconTop, iconLeft + albumArtSize, iconTop + albumArtSize)
            canvas.drawRoundRect(artRect, 16f, 16f, iconPaint)
            albumArtBitmap?.let { canvas.drawBitmap(it, null, artRect, iconPaint) }
        } else {
            // Fall back to app icon, larger
            val largeIconSize = 64f
            val iconCenterX = iconLeft + albumArtSize / 2 - largeIconSize / 2
            val iconCenterY = iconTop + albumArtSize / 2 - largeIconSize / 2
            appIconBitmap?.let { bitmap ->
                val iconRect = RectF(iconCenterX, iconCenterY, iconCenterX + largeIconSize, iconCenterY + largeIconSize)
                canvas.drawBitmap(bitmap, null, iconRect, iconPaint)
            }
        }

        // Draw title and subtitle
        val textStartX = iconLeft + albumArtSize + 16f
        val textStartY = iconTop + 25f

        textPaint.textSize = 18f * alpha
        textPaint.alpha = (255 * alpha).toInt()
        val title = mediaState?.title ?: currentNotification?.title ?: "Dynamic Now Bar"
        canvas.drawText(title, textStartX, textStartY, textPaint)

        textPaint.alpha = 255 // Reset

        subtitlePaint.textSize = 14f * alpha
        subtitlePaint.alpha = (200 * alpha).toInt()
        val subtitle = mediaState?.artist ?: currentNotification?.content ?: ""
        if (subtitle.isNotEmpty()) {
            canvas.drawText(subtitle, textStartX, textStartY + 28f, subtitlePaint)
        }
        subtitlePaint.alpha = 200 // Reset

        // Draw media controls
        if (mediaState != null || currentNotification?.isMediaNotification == true) {
            drawMediaControls(canvas, width, height, alpha)
        }

        // Draw notification count indicator
        // This would show stacked notifications count
    }

    /**
     * Draw media control buttons in expanded mode.
     */
    private fun drawMediaControls(canvas: Canvas, width: Float, height: Float, alpha: Float) {
        val buttonY = height - 50f
        val buttonSpacing = 60f
        val centerX = width / 2

        // Previous button
        drawControlButton(canvas, "⏮", centerX - buttonSpacing, buttonY, alpha)

        // Play/Pause button
        val playIcon = if (mediaState?.isPlaying == true) "⏸" else "▶"
        drawControlButton(canvas, playIcon, centerX, buttonY, alpha, isPrimary = true)

        // Next button
        drawControlButton(canvas, "⏭", centerX + buttonSpacing, buttonY, alpha)
    }

    /**
     * Draw a single control button.
     */
    private fun drawControlButton(
        canvas: Canvas,
        icon: String,
        centerX: Float,
        centerY: Float,
        alpha: Float,
        isPrimary: Boolean = false
    ) {
        val buttonRadius = if (isPrimary) 24f else 18f
        val buttonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isPrimary) {
                Color.argb((230 * alpha).toInt(), 233, 69, 96)
            } else {
                Color.argb((100 * alpha).toInt(), 255, 255, 255)
            }
            style = Paint.Style.FILL
        }

        canvas.drawCircle(centerX, centerY, buttonRadius, buttonPaint)

        textPaint.textSize = if (isPrimary) 20f else 14f
        textPaint.alpha = (255 * alpha).toInt()
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(icon, centerX, centerY + textPaint.textSize / 3, textPaint)
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.alpha = 255
    }

    /**
     * Draw the colored edge glow around the capsule.
     */
    private fun drawEdgeGlow(canvas: Canvas, width: Float, height: Float) {
        val glowIntensity = if (isExpanded) 0.8f else 0.4f
        glowPaint.color = Color.argb((80 * glowIntensity).toInt(),
            Color.red(vibrantColor),
            Color.green(vibrantColor),
            Color.blue(vibrantColor)
        )
        glowPaint.strokeWidth = 2f
        canvas.drawRoundRect(
            capsuleRect.left + 1f,
            capsuleRect.top + 1f,
            capsuleRect.right - 1f,
            capsuleRect.bottom - 1f,
            cornerRadius,
            cornerRadius,
            glowPaint
        )
    }

    // ==================== Public API ====================

    /**
     * Set the notification to display and extract dynamic colors.
     */
    fun setNotification(notification: NowBarNotification) {
        currentNotification = notification
        appIconBitmap = notification.icon
        albumArtBitmap = notification.largeIcon

        // Extract colors from the app icon
        notification.icon?.let { icon ->
            extractColors(icon)
        }

        requestLayout()
        invalidate()
    }

    /**
     * Set the media playback state.
     */
    fun setMediaState(state: MediaPlaybackState) {
        mediaState = state
        albumArtBitmap = state.albumArt

        // Extract colors from album art
        state.albumArt?.let { art ->
            extractColors(art)
        }

        requestLayout()
        invalidate()
    }

    /**
     * Expand the Now Bar to show full details.
     */
    fun expand() {
        if (isExpanded) return
        isExpanded = true
        onExpandCallback?.invoke()
        animateSize(expandedWidth, expandedHeight)
    }

    /**
     * Collapse the Now Bar to compact form.
     */
    fun collapse() {
        if (!isExpanded) return
        isExpanded = false
        onCollapseCallback?.invoke()
        animateSize(compactWidth, compactHeight)
    }

    /**
     * Animate the size change with spring physics.
     */
    private fun animateSize(targetWidth: Float, targetHeight: Float) {
        expandAnimator?.cancel()

        val startWidth = currentWidth
        val startHeight = currentHeight

        expandAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 350
            interpolator = OvershootInterpolator(1.2f)
            addUpdateListener { animator ->
                val progress = animator.animatedValue as Float
                currentWidth = startWidth + (targetWidth - startWidth) * progress
                currentHeight = startHeight + (targetHeight - startHeight) * progress

                requestLayout()
                invalidate()
            }
            start()
        }
    }

    /**
     * Extract dominant and vibrant colors from a bitmap using Palette API.
     */
    private fun extractColors(bitmap: Bitmap) {
        scope.launch {
            try {
                val palette = withContext(Dispatchers.Default) {
                    Palette.from(bitmap).generate()
                }

                dominantColor = palette.getDominantColor(Color.parseColor("#1A1A2E"))
                vibrantColor = palette.getVibrantColor(Color.parseColor("#E94560"))

                invalidate()
            } catch (e: Exception) {
                Log.e(TAG, "Error extracting colors", e)
            }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        scope.cancel()
        expandAnimator?.cancel()
    }

    companion object {
        private const val TAG = "NowBarView"
    }
}
