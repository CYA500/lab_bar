# Dynamic Now Bar

A premium Android floating notification experience inspired by Samsung's One UI 7 Now Bar feature. Dynamic Now Bar captures incoming notifications and displays them as an elegant, interactive floating capsule overlay on top of all apps and the lock screen.

## Features

- **Floating Capsule Overlay**: Pill-shaped glassmorphism notification bar that floats above all apps
- **Notification Listener**: Captures notifications from all apps in real-time
- **Dynamic Colors**: Uses Android Palette API to extract dominant colors from app icons
- **Media Controls**: Integrated playback controls for music and media notifications
- **Smooth Animations**: Spring physics animations with Lottie support
- **Lock Screen Support**: Adapts position based on screen state
- **Gesture Support**: Tap to expand, swipe to dismiss, vertical scroll through stacked notifications
- **Auto-Hide**: Automatically hides after 10 seconds of inactivity

## Requirements

- **Minimum Android Version**: API 34 (Android 14)
- **Target Android Version**: API 36 (Android 16)
- **Language**: Kotlin
- **Build System**: Gradle with Kotlin DSL

## Tech Stack

- Jetpack Compose for UI
- WindowManager for overlay
- NotificationListenerService for capture
- MediaSessionManager for media controls
- Palette API for dynamic theming
- Lottie for animations
- Coroutines for async operations

## Architecture

```
com.dynamic.nowbar/
├── MainActivity.kt              # Setup screen with permission requests
├── NowBarApplication.kt         # Application class with notification channel
├── service/
│   ├── NowBarNotificationService.kt  # Notification listener
│   ├── NowBarOverlayService.kt       # Floating window manager
│   └── BootReceiver.kt              # Auto-start on boot
├── ui/
│   ├── NowBarView.kt            # Custom Canvas-based view
│   └── NowBarCompose.kt         # Jetpack Compose alternative
└── util/
    └── NotificationUtils.kt     # Helper functions
```

## Permissions

The app requires these permissions:

1. **SYSTEM_ALERT_WINDOW** - Display over other apps
2. **BIND_NOTIFICATION_LISTENER_SERVICE** - Read notifications
3. **FOREGROUND_SERVICE** - Keep service running
4. **RECEIVE_BOOT_COMPLETED** - Auto-start on boot

## Building

### Local Build

```bash
./gradlew assembleRelease
```

The APK will be at: `app/build/outputs/apk/release/app-release.apk`

### CI/CD (GitHub Actions)

The project includes a GitHub Actions workflow that automatically builds the APK on every push to `main` or `develop` branches. The built APK is uploaded as an artifact.

## Setup

1. Install the APK
2. Open the app
3. Grant "Display over other apps" permission
4. Grant "Notification access" permission
5. Toggle the service on

The Now Bar will now appear whenever you receive a notification!

## License

MIT License - Free for personal and commercial use.
