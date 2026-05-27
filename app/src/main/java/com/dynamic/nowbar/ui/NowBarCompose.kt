package com.dynamic.nowbar.ui

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import com.dynamic.nowbar.service.NowBarNotificationService.MediaPlaybackState
import com.dynamic.nowbar.service.NowBarNotificationService.NowBarNotification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Jetpack Compose version of the Now Bar UI.
 * Provides a modern declarative implementation with rich animations.
 */

/**
 * Main Now Bar composable that handles both compact and expanded states.
 */
@Composable
fun NowBarCompose(
    notification: NowBarNotification?,
    mediaState: MediaPlaybackState?,
    isExpanded: Boolean,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onDismiss: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var dominantColor by remember { mutableStateOf(Color(0xFF1A1A2E)) }
    var vibrantColor by remember { mutableStateOf(Color(0xFFE94560)) }

    // Extract colors from icon/album art
    LaunchedEffect(notification?.icon, mediaState?.albumArt) {
        val bitmap = notification?.icon ?: mediaState?.albumArt
        bitmap?.let {
            val colors = extractColors(it)
            dominantColor = colors.first
            vibrantColor = colors.second
        }
    }

    val targetHeight = if (isExpanded) 220.dp else 80.dp
    val animatedHeight by animateFloatAsState(
        targetValue = targetHeight.value,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "height"
    )

    val scale by animateFloatAsState(
        targetValue = if (isExpanded) 1.05f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "scale"
    )

    Box(
        modifier = modifier
            .fillMaxWidth(if (isExpanded) 0.95f else 0.8f)
            .height(animatedHeight.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                // Draw glassmorphism background with blur effect
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            dominantColor.copy(alpha = 0.85f),
                            Color(0xFF0D0D1A).copy(alpha = 0.95f)
                        )
                    ),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(40f, 40f),
                    size = size
                )

                // Draw top highlight for glass effect
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.15f),
                            Color.Transparent
                        )
                    ),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(40f, 40f),
                    size = Size(size.width, size.height * 0.5f)
                )

                // Draw colored edge glow
                drawRoundRect(
                    color = vibrantColor.copy(alpha = 0.6f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(40f, 40f),
                    size = size,
                    style = Stroke(width = 2f)
                )
            }
            .clickable {
                if (isExpanded) onCollapse() else onExpand()
            },
        contentAlignment = Alignment.Center
    ) {
        // Blur background overlay
        Box(
            modifier = Modifier
                .matchParentSize()
                .blur(20.dp)
                .alpha(0.3f)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            dominantColor.copy(alpha = 0.5f),
                            Color.Transparent
                        )
                    )
                )
        )

        // Content
        if (isExpanded) {
            ExpandedContent(
                notification = notification,
                mediaState = mediaState,
                vibrantColor = vibrantColor,
                onCollapse = onCollapse,
                onDismiss = onDismiss,
                onPlayPause = onPlayPause,
                onSkipNext = onSkipNext,
                onSkipPrevious = onSkipPrevious
            )
        } else {
            CompactContent(
                notification = notification,
                mediaState = mediaState,
                vibrantColor = vibrantColor
            )
        }
    }
}

/**
 * Compact mode content - shows minimal info.
 */
@Composable
private fun CompactContent(
    notification: NowBarNotification?,
    mediaState: MediaPlaybackState?,
    vibrantColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // App/Album icon
        val icon = notification?.icon ?: mediaState?.albumArt
        if (icon != null) {
            Image(
                bitmap = icon.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(vibrantColor.copy(alpha = 0.3f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (mediaState != null) Icons.Default.MusicNote else Icons.Default.Notifications,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Title
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = mediaState?.title ?: notification?.title ?: "Now Bar",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (mediaState?.isPlaying == true) {
                Text(
                    text = "▶ ${mediaState.artist ?: "Playing"}",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 13.sp,
                    maxLines = 1
                )
            }
        }

        // Animated equalizer or media indicator
        if (mediaState?.isPlaying == true) {
            AudioVisualizerBars(vibrantColor)
        }
    }
}

/**
 * Expanded mode content with full controls.
 */
@Composable
private fun ExpandedContent(
    notification: NowBarNotification?,
    mediaState: MediaPlaybackState?,
    vibrantColor: Color,
    onCollapse: () -> Unit,
    onDismiss: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        // Top row: Icon + Title + Dismiss
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val icon = notification?.icon ?: mediaState?.albumArt
            if (icon != null) {
                Image(
                    bitmap = icon.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(16.dp)),
                    contentScale = ContentScale.Crop
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = mediaState?.title ?: notification?.title ?: "Dynamic Now Bar",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = mediaState?.artist ?: notification?.content ?: "",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = Color.White.copy(alpha = 0.7f)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Media controls
        if (mediaState != null || notification?.isMediaNotification == true) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Previous
                IconButton(
                    onClick = onSkipPrevious,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = "Previous",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(modifier = Modifier.width(24.dp))

                // Play/Pause
                IconButton(
                    onClick = onPlayPause,
                    modifier = Modifier
                        .size(64.dp)
                        .background(
                            color = vibrantColor,
                            shape = CircleShape
                        ),
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = Color.Transparent
                    )
                ) {
                    if (mediaState?.isPlaying == true) {
                        // Lottie pause animation could be used here
                        Icon(
                            imageVector = Icons.Default.Pause,
                            contentDescription = "Pause",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(24.dp))

                // Next
                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Next",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Progress bar
            if (mediaState != null && mediaState.duration > 0) {
                val progress = mediaState.position.toFloat() / mediaState.duration.toFloat()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.2f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(vibrantColor)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Collapse indicator
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onCollapse() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = "Collapse",
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Animated audio visualizer bars for the compact view.
 */
@Composable
private fun AudioVisualizerBars(color: Color) {
    val barCount = 4
    val barHeights = remember { List(barCount) { androidx.compose.animation.core.Animatable(4f) } }

    barHeights.forEachIndexed { index, animatable ->
        LaunchedEffect(Unit) {
            while (true) {
                val target = (4f + kotlin.random.Random.nextFloat() * 16f)
                animatable.animateTo(
                    targetValue = target,
                    animationSpec = tween(200 + index * 50)
                )
            }
        }
    }

    Row(
        modifier = Modifier.size(24.dp, 20.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        barHeights.forEach { height ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(height.value.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}

/**
 * Extract dominant and vibrant colors from a bitmap.
 */
private suspend fun extractColors(bitmap: Bitmap): Pair<Color, Color> {
    return withContext(Dispatchers.Default) {
        try {
            val palette = Palette.from(bitmap).generate()
            val dominant = palette.getDominantColor(0xFF1A1A2E.toInt())
            val vibrant = palette.getVibrantColor(0xFFE94560.toInt())
            Pair(Color(dominant), Color(vibrant))
        } catch (e: Exception) {
            Pair(Color(0xFF1A1A2E), Color(0xFFE94560))
        }
    }
}

/**
 * Extension function to convert an int color to Compose Color.
 */
fun Int.toComposeColor(): Color = Color(this)
