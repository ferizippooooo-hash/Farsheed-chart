# Changelog

## 0.8.3 — 25 December 2026

- Removed the obsolete 15-minute minimum-timeframe instruction; chart acceptance is based on image and candle readability, not timeframe.
- Synchronized the displayed app version and Android package version to 0.8.3.
- Added a Gradle 8.9 wrapper and standard Android build exclusions.
- Hardened real-chart CI reporting: instrumentation output is exported from Android logcat and validated for all four source images before artifact upload.
- Added Android lint to the CI validation sequence.


## 0.8.0 — 11 December 2026

- Added the CHARTROO IMAGE GUARD first-pass gate for common red/green candlestick screenshots.
- Added pixel-based candle extraction and estimated OHLC reconstruction.
- Added visible market-structure, EMA 9/21, RSI 14, DMI/ADX 14, visual-range, range-position, breakout, retest, and wick-sweep observations.
- Added conservative rejection for low-quality images, random color images, and histogram-like bars without candle wicks.
- Replaced the home contact decoration with vector-style email and Telegram symbols.
- Added four JVM unit tests and updated GitHub Actions to run tests before building.
- Preserved existing themes, profile preferences, app ID, image picker scope, and support channels.

### Known limitations

This is a heuristic prototype, not a trained image-recognition model or a validated trading system. Calculations are based on approximate pixels, not exchange OHLC. It does not identify symbols/timeframes or read volume, market depth, funding, open interest, or live quotes. It does not produce entry, stop-loss, take-profit, or guaranteed signals.
