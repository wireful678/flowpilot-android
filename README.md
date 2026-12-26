# FlowPilot Android Automation

FlowPilot is an offline-first Android automation app built with Kotlin,
Jetpack Compose Material 3, Room, WorkManager, and Android system event
services. Automations store a JSON-serializable trigger and ordered action
steps locally; each run records status, elapsed time, and output/error details.

## Build the APK

Install JDK 17 and Android SDK platform/build tools for API 34, then set
`ANDROID_HOME` (or `ANDROID_SDK_ROOT`). The project uses Gradle 8.7 and Android
Gradle Plugin 8.6.1.

- Windows PowerShell: `.\gradlew.bat assembleDebug`
- macOS/Linux/Git Bash: `./gradlew assembleDebug`
- Output: `app/build/outputs/apk/debug/app-debug.apk`

The launcher scripts bootstrap the Gradle 8.7 distribution; no Android Studio
or checked-in wrapper JAR is needed. GitHub Actions uses `gradle/actions/setup-gradle@v4`
and builds the same APK on pushes to `main` and on manual workflow dispatch.

## Android permissions and behavior

Enable the FlowPilot Accessibility Service for text-based UI click actions and
Notification Access for notification triggers. The dashboard links to Android's
settings pages for these capabilities, exact alarms, and battery optimization.
Interval schedules use WorkManager (minimum 15 minutes); five-field cron
schedules use exact alarms when granted and fall back to delayed WorkManager.
Device event monitoring is an ongoing foreground service; Android may still
restrict background behavior based on device policy and manufacturer settings.

Notification actions require notification permission on Android 13+. Apps must
be installed and launchable to use launch-app steps. Root access is not requested
or used. HTTP actions and webhook polling require HTTPS endpoints.
Android may prevent an automation from opening another app while FlowPilot is
backgrounded; use that action only where the device permits background activity
launches.

## Optional sync service

See [backend/README.md](backend/README.md) for the Fastify/PostgreSQL webhook
queue and JSON backup API deployable as a Render Blueprint.
