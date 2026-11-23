# VehicleGateOffline (starter)

Android offline prototype: CameraX preview + Korean ML Kit OCR + voice feedback + temporary in-session vehicle list.

## Build
GitHub Actions workflow is included at `.github/workflows/android.yml`.
Push to `main`/`master`, or run workflow manually. Download artifact `VehicleGateOffline-debug-apk`.

## Limitations of this starter
- Registration list is in memory only and resets when the app closes; persistent database, entry/exit logging, plate-region filtering, and admin settings are not yet implemented.
- OCR reads camera frames and attempts to extract a Korean-style plate pattern; lighting, angle, distance, plate format, and motion can affect accuracy. Confirm results before acting on them.
- Debug APK is unsigned for production distribution.
