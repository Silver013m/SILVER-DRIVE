# SILVER DRIVE — Android app

Premium automotive driving companion, offline-first.

## Implemented
- Kotlin + Jetpack Compose
- Premium black / silver / gold cockpit interface
- Route duration estimator from user-entered distance and average speed; inputs saved locally
- Foreground GPS permission flow and live speed display from recent, reasonably accurate location fixes
- Mock-location fixes are not used for speed display
- Foreground trip recorder: start/end controls, filtered GPS segment distance, elapsed time, average speed, and last-trip summary
- Trip inputs and current recording state are stored locally with SharedPreferences

## Important limitations
- Trip recording currently operates while the app is open. It is not a background/foreground service and may stop receiving location updates when the app is backgrounded or the process is killed.
- Distance is an estimate based on GPS points and may be inaccurate in tunnels, urban canyons, poor reception, or low-accuracy conditions.
- The app is not a navigation system. Do not interact with it while driving; set up and start a trip while safely parked.
- Compass, fuel cost tracking, multi-entry trip history, and automated tests are not implemented yet.

## Build
Open this folder in Android Studio (Koala or newer), allow Gradle sync, then run the app configuration.

Package: com.silver.drive
