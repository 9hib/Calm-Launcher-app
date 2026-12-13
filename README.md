# Calm Launcher (هادئ)

A minimal Android launcher written in Kotlin (no third-party libraries).

## Features
- Minimal home screen inspired by Niagara Launcher: clock, favorites list, swipe up for all apps with search
- Hijri (Umm al-Qura) and Gregorian dates
- Offline prayer times with a live countdown to the next prayer (9 calculation methods, Hanafi Asr, per-prayer minute adjustment)
- Live wallpaper that shows the dates and prayer countdown on the lock screen
- Automatic or manual location

## Build
1. Open the folder in Android Studio and wait for Gradle sync
2. Build > Build APK(s)
3. APK: `app/build/outputs/apk/debug/app-debug.apk`

Requirements: Android 8.0+ (API 26), JDK 17.

## Notes
Android does not let normal apps modify the system lock screen, so the dates and prayer times are drawn by a live wallpaper set for the lock screen.
