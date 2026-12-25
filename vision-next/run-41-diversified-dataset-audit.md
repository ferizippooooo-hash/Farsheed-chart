# Vision Next — Run 41 dataset audit

- Workflow: [Run 41](https://github.com/ferizippooooo-hash/Farsheed-chart/actions/runs/51796698200)
- Branch: `vision-next/rf-detr-candle-proof`
- Commit: `551e07c2d3a2e51e4220291ba756bc8ff36c5f1c`
- Result: CI success (2026-12-25).

## Workflow validation

All workflow steps completed successfully, including Python syntax checks, validator unit tests, renderer pilot, eight market dataset downloads/builds, strict COCO validation, RF-DETR runtime smoke, and artifact upload.

Artifact: `rfdetr-2xlarge-real-chart-smoke` (ID `17852074131`, SHA-256 `e30ea02b58c57d877e45aba60a57cd511a61d1977800fef9e770da046c47f504`).

## Diversified OHLC dataset

The workflow produced eight independent datasets from Binance Spot public OHLC archives for November 2026:

- Symbols: BTCUSDT, ETHUSDT, BNBUSDT, SOLUSDT.
- Intervals: 1m and 15m.
- Each image: 80 chronological candles, rendered at the configured chart resolution.
- Each dataset has chronological, non-overlapping train/valid/test windows.

| Interval | Per-symbol images | Per-symbol candles | Split images (train / valid / test) |
|---|---:|---:|---:|
| 1m | 540 | 43,200 | 378 / 81 / 81 |
| 15m | 36 | 2,880 | 25 / 5 / 6 |

Aggregate across all four symbols and both intervals:

- 2,304 rendered images.
- 184,320 candle instances with generated COCO segmentation annotations.
- 1,612 train images, 344 validation images, 348 test images.

The renderer records per-image style metadata. In the produced training splits, every image has a distinct style configuration within its own dataset. Style variation includes candle width ratio, plot margins, horizontal grid density, optional vertical grid, and optional right-axis labels. Palette variation is also applied by the renderer.

## Independent artifact inspection

The downloaded artifact was inspected after CI:

- All eight manifests agree with their COCO split files.
- All eight datasets contain exactly 80 annotations per image.
- Annotation IDs are unique within each split.
- Every annotation references an existing image and has a positive area, a non-empty segmentation, and a four-value bounding box.
- No structural COCO annotation errors were found.

This is a structural integrity audit, not a full pixel-by-pixel independent rasterization proof. The labels are exact by construction from the renderer, but the renderer and label generator share the same implementation; a separate raster-mask equivalence test remains desirable.

## Visual review

A contact sheet of one training image from each of the eight symbol/interval datasets was reviewed. The examples show continuous financial candlestick sequences with visible bodies, upper/lower wicks, varied market movement, and right-axis labels. These remain renderer-generated images, not screenshots from TradingView or other charting platforms.

## RF-DETR status — still not approved

The same run's RF-DETR-Seg-2XLarge inference used COCO-pretrained weights only (zero-shot). On all four held-out real CHARTROO screenshots it returned exactly one broad class-7 mask covering most of the chart/image area:

| Real screenshot | Detections | Confidence | Inference |
|---|---:|---:|---|
| BTCUSDT.P 2026-11-27 20:20 | 1 | 0.6047 | Broad mask; not candle instances |
| BTCUSDT.P 2026-12-25 13:47 | 1 | 0.5200 | Broad mask; not candle instances |
| BTCUSDT.P 2026-12-25 14:04 | 1 | 0.4737 | Broad mask; not candle instances |
| btc_chart_test | 1 | 0.3673 | Broad mask; not candle instances |

Observed inference time was approximately 2.52–2.96 seconds per image on this GitHub runner. This confirms runtime execution only. It does not demonstrate candle recognition, and it is not an accuracy result.

## Decision

- **Approved:** diversified OHLC data acquisition, rendering, artifact production, and structural COCO validation.
- **Not approved:** RF-DETR candle recognition, model training completion, Android integration, or CHARTROO release use.
- **Next:** add independent mask rasterization checks and hard-negative/real-chart adaptation data; then train with GPU and evaluate on separately annotated real screenshots. Keep the four existing real screenshots held out until they receive ground-truth annotations.
