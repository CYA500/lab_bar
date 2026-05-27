# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.kts.

# Keep NotificationListenerService
-keep class android.service.notification.NotificationListenerService { *; }
-keep class com.dynamic.nowbar.service.NowBarNotificationService { *; }
-keep class com.dynamic.nowbar.service.NowBarOverlayService { *; }
-keep class com.dynamic.nowbar.service.BootReceiver { *; }

# Keep data classes used for IPC/broadcasts
-keep class com.dynamic.nowbar.service.NowBarNotificationService$NowBarNotification { *; }
-keep class com.dynamic.nowbar.service.NowBarNotificationService$MediaPlaybackState { *; }

# Keep custom views
-keep class com.dynamic.nowbar.ui.NowBarView { *; }

# Keep Lottie
-keep class com.airbnb.lottie.** { *; }
-dontwarn com.airbnb.lottie.**

# Keep Palette API
-keep class androidx.palette.graphics.Palette { *; }

# General Android rules
-keepattributes *Annotation*
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature
-keepattributes Exceptions

# Keep Compose
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**

# Keep Kotlin coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# Gson
-keep class com.google.gson.** { *; }
-dontwarn com.google.gson.**
