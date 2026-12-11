# SILVER DRIVE — Android app

Premium automotive driving companion, offline-first.

## Implemented
- Kotlin + Jetpack Compose dashboard
- Route duration estimator with locally saved inputs
- Foreground GPS permission flow and live speed display
- Start/end trip controls with GPS-derived distance, elapsed time, average speed, and a locally saved last-trip summary
- Location foreground service with an ongoing notification, allowing trip recording while the activity is not visible
- GPS filtering for stale, inaccurate, mock, and implausible location segments

## Limitations
- Background tracking depends on Android location permission, device location settings, and vendor battery-management policies. Force-stopping the app or restricting background activity can stop tracking.
- Location-derived distance is an estimate and can be inaccurate in tunnels, dense urban areas, or poor reception.
- The current service keeps only the last trip summary; multi-trip history, compass, fuel cost tracking, and automated unit tests remain future work.
- This app is not a navigation system. Configure it while safely parked; never interact with it while driving.

## Build
Open in Android Studio, sync Gradle, then run the app configuration.

Package: com.silver.drive
