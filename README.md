# VTWFast

Independent Android video editor project.

## Structure

The project keeps source files shallow (maximum three nested project folders for the main Java source):

- `app/src/MainActivity.java` — main Android activity
- `app/src/AndroidManifest.xml` — app manifest
- `app/build.gradle` — Android app configuration
- `.github/workflows/android.yml` — Android build on every branch push and manual dispatch

## Build

Open the repository in Android Studio or run `gradle assembleDebug` with JDK 17 and Android SDK 35.

The current starter version supports importing multiple videos and sequential playback. Other editing controls are UI placeholders pending implementation.
