# SILVER DRIVE — Android starter

Premium automotive driving companion, offline-first.

## Stage 2
- Kotlin + Jetpack Compose
- Premium black / silver / gold cockpit interface
- Route duration estimator from user-entered distance and average speed
- Route estimator inputs are saved locally with SharedPreferences
- Live speed is explicitly shown as unavailable until GPS tracking is implemented
- Scrollable layout for smaller screens

## Build
Open this folder in Android Studio (Koala or newer), allow Gradle sync, then run the `app` configuration.

Package: `com.silver.drive`

## Current limitations
GPS trip tracking, background trip service, compass, fuel calculations, trip history, and automated tests are not implemented yet. The ETA is a simple distance ÷ average-speed estimate and excludes traffic, breaks, and road conditions. Do not use it as navigation guidance.
