# CHARTROO

Android app prototype for chart education and image review.

## Version 0.5.0
- Kotlin + Jetpack Compose; minimum Android 6.0 (API 23).
- Persian RTL interface with four dark neon themes: Neon Blue, Purple Glow, Green Matrix, Dark Gold.
- Redesigned dashboard, neon gradient feature tiles, chart-inspired brand mark and custom launcher icon.
- Gallery image selection and preview (no camera flow).
- Learning topics, local profile name and persistent profile-photo URI.
- Direct email and Telegram links.

## Capability status
The chart screen currently selects and previews an image only. It does not yet classify chart images or perform technical analysis. No fabricated analysis or buy/sell signals are generated. A validated image-recognition and chart-analysis pipeline remains a separate development task.

## Contact
- Email: feri.zippooooo@gmail.com
- Telegram: https://t.me/chartroo

## Build
The GitHub Actions workflow at `.github/workflows/android.yml` builds a debug APK with Java 17, Gradle 8.9 and Android SDK 35. Run it from the repository's Actions tab.
\n\n## Version 0.5.0 updates\n- Corrected Latin brand wordmark direction in the RTL interface.\n- Added system Back handling to return from inner pages to Home.\n- Added a persistent sound-effects toggle (off by default) with a very short navigation tone.\n- Improved profile save feedback and profile-photo persistence/display.\n- Updated the launcher icon with a circular neon chart mark.\n