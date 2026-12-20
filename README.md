# Healthchecks widget for Android

Monitor a Healthchecks.io project on your home screen. Tap **>>** for the scrolling list of checks and **<<** to return. Tap **↻** to refresh or the footer text to change settings.

## Build and install

Use JDK 17 or 21, Android SDK Platform 35 and Build Tools 35.0.0. Set `ANDROID_HOME` or configure the SDK in Android Studio.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Android 8.0 or later is required. This app is a widget. After installing, long-press an empty space on the home screen and select **Widgets → Healthchecks**.

## Connect a project

1. Create a read-only API key in Healthchecks.io project settings. Use a project key, never a ping URL.
2. Enter a label and paste the key or scan a QR code containing the plain key. Generate the code offline on a trusted device. Scanning requires Google Play services and may require a one-time scanner download.
3. Tap **Test connection**, check the count, optionally enable notifications and tap **Add widget**. Widgets using the same key share the project label, refreshes and alert preferences.
4. To change preferences, tap the footer, leave the key field blank to reuse the saved key, test and save.

Background refresh runs approximately every 15 minutes. Android may defer it. Brief incidents can go undetected. Use a separate real-time alert channel for time-critical monitoring.

[Widget specification](docs/widget.md) · [QR setup](docs/widget.md#project-setup-and-qr-import) · [Notification rules](docs/widget.md#optional-project-notifications) · [Interactive design preview](docs/preview.html) (open locally in a browser)

## Releases

Start with the [Google Play deployment checklist](docs/play-store-checklist.md).

[Configure Android CI and Google Play deployments](docs/releases.md) before pushing to main or creating a version tag.
