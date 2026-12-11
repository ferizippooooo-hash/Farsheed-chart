# CHARTROO 0.8.0

Android chart-image review prototype built with Kotlin and Jetpack Compose.

## Included in 0.8.0

- Preserves the existing Persian RTL interface, four dark neon themes, profile, and local preferences.
- Replaces the old email/arrow decoration on the home screen with clear vector-style email and Telegram marks.
- Adds **CHARTROO IMAGE GUARD**, a first-pass image gate for common red/green candlestick screenshots.
- Adds a lightweight pixel-based candle extractor and technical-analysis report.
- Computes RSI(14), EMA(9/21) alignment, ATR-relative visual range, and DMI/ADX(14) when enough candles can be extracted.
- Uses recent swing highs/lows to describe a basic visible market structure and short-range break attempt.
- Does not request camera access or network access; image selection is from the device's file picker.
- Adds JVM unit tests with synthetic chart and non-chart images. CI runs tests before building the debug APK.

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

GitHub Actions uses Java 17, Gradle 8.9, Android SDK 35, and the project's existing Android Gradle Plugin 8.7.3 / Kotlin 2.0.21 versions. The workflow runs `testDebugUnitTest` before `assembleDebug`.

Open the repository's **Actions** tab after committing to `main`. Download the artifact named `CHARTROO-v0.8.0-debug-apk` only after the workflow completes successfully.

## Support

- Email: feri.zippooooo@gmail.com
- Telegram: https://t.me/chartroo
