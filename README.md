# CHARTROO 0.8.3

Android chart-image review prototype built with Kotlin and Jetpack Compose.

## Included in 0.8.3

- Preserves the existing Persian RTL interface, four dark neon themes, profile, and local preferences.
- Replaces the old email/arrow decoration on the home screen with clear vector-style email and Telegram marks.
- Adds **CHARTROO IMAGE GUARD**, a first-pass image gate for common red/green candlestick screenshots.
- Adds a lightweight pixel-based candle extractor and technical-analysis report.
- Computes RSI(14), EMA(9/21) alignment, ATR-relative visual range, and DMI/ADX(14) when enough candles can be extracted.
- Uses recent swing highs/lows to describe a basic visible market structure and short-range break attempt.
- Does not request camera access or network access; image selection is from the device's file picker.
- Adds JVM unit tests and Android instrumentation baseline tests over committed real PNG chart screenshots.
- CI uses the checked-in Gradle 8.9 wrapper, runs unit tests and Android lint, executes the real-chart instrumentation test, and builds the debug APK.

## Important capability boundaries

This version is a **heuristic prototype**, not a trained chart-recognition model and not a production-validated trading system.

The image gate currently supports common red/green candlesticks with visible wicks. It may reject charts with monochrome candles, unusual color palettes, very dense candles, heavy overlays, or cropped chart areas. A passing image is not proof that every candle was reconstructed perfectly.

Indicator calculations run on approximate OHLC values recovered from pixels. Exact prices, symbol, exchange, timeframe, volume, order-book liquidity, funding, open interest, and other market data are not inferred. RSI and DMI/ADX outputs must therefore be treated as visual estimates, not exchange-grade values. The ATR-like display is normalized to the visible chart panel and is not a quoted market ATR value.

No entry, stop-loss, take-profit, or guaranteed buy/sell signal is generated. The report describes evidence visible in the selected image only. A future trained model should be evaluated on independently labelled real screenshots across platforms, themes, instruments, and timeframes before any stronger capability claim is made.

## Architecture

- `engine/ChartModels.kt`: platform-independent image and report models.
- `engine/ChartVisionEngine.kt`: red/green candle candidate extraction and image guard.
- `engine/TechnicalAnalysisEngine.kt`: trend structure and technical indicator calculations.
- `MainActivity.kt`: Compose UI, bounded bitmap decoding, and asynchronous analysis.

The old Android application ID and namespace are intentionally preserved so this update can replace the existing installation without creating a different app identity.

## Build

Use `./gradlew` (or `gradlew.bat` on Windows). The checked-in wrapper pins Gradle 8.9. GitHub Actions uses Java 17 and Android SDK 35 with Android Gradle Plugin 8.7.3 / Kotlin 2.0.21. CI runs unit tests, Android lint, the real-chart instrumentation baseline, and the debug APK build.

Open the repository's **Actions** tab after committing to `main`. Download the artifact named `CHARTROO-debug-apk` only after the workflow completes successfully.

## Support

- Email: feri.zippooooo@gmail.com
- Telegram: https://t.me/chartroo
