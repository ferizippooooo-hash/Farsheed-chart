# CHARTROO 0.8.0 — Research and calculation notes

Review date: 11 December 2026

## Indicator definitions used in the prototype

- **RSI(14):** uses Wilder-style smoothed average gains and losses. RSI is a momentum measure, not a standalone buy/sell trigger. TradingView's calculation notes describe the 0–100 range and the common 70/30 reference levels, while also emphasizing that interpretation depends on context: https://www.tradingview.com/support/solutions/43000502338-relative-strength-index-rsi/
- **DMI / ADX(14):** +DI and -DI are used for directional comparison; ADX itself measures trend strength rather than bullish/bearish direction. The implementation uses Wilder-style smoothed directional movement and true range: https://www.tradingview.com/support/solutions/43000589099-average-directional-index-adx/
- **ATR(14):** true range includes the current high/low range and gaps against the previous close. ATR measures volatility, not direction: https://www.tradingview.com/support/solutions/43000501823-average-true-range-atr/

Because 0.8.0 reconstructs approximate OHLC values from pixels and does not calibrate the price axis, it does not display a market-price ATR. The UI labels its ATR-derived measure as a visual range normalized to the visible plot area. RSI and DMI/ADX remain estimates until the engine can read exact data or the chart can be calibrated and reconstructed with validated accuracy.

## Current on-device ML options

Android's current developer documentation describes LiteRT as the supported runtime for deploying custom on-device models, with CPU/GPU acceleration and a Play-services delivery option: https://developer.android.com/ai/custom. The documentation was updated 18 November 2026. A trained model could be integrated later, but a runtime alone is not a recognition model; model weights, training data, held-out evaluation, device profiling, and licensing review are still required.

## Candidate chart-image dataset for a later ML phase

FinChaPS 1D/2D was published on 2 November 2026. Its 2D portion contains 235,596 **synthetic** candlestick images across nine classes (eight named chart patterns plus Normal/Other); its 1D portion contains 271,180 synthetic closing-price sequences. The dataset page lists a CC BY 4.0 licence: https://data.mendeley.com/datasets/h9nb3bdntg/1

This dataset is a possible research/benchmark starting point, not evidence that a model trained on synthetic samples will recognize real TradingView, exchange, or mobile screenshots. It is not downloaded, bundled, or used to train the 0.8.0 engine. Any future model must be validated on independent, human-checked real screenshots from multiple platforms, themes, instruments, and timeframes, including non-chart images and difficult false-positive cases.

## Deliberate scope decisions in 0.8.0

- Keep processing local and lightweight; no market-data API or network permission is added.
- Use a conservative first-pass visual gate for common red/green candlesticks with visible wicks.
- Decline analysis when candle extraction is too weak or the image resembles a histogram instead of a candlestick chart.
- Do not infer the symbol, exchange, timeframe, exact prices, volume, order-book data, funding, open interest, or a higher timeframe from a single screenshot.
- Do not generate entry, stop-loss, take-profit, or guaranteed trading signals.
