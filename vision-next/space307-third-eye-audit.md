# Space307 Chart Detector — Third-Eye Audit

Status: **accepted as a third-eye research candidate; not yet integrated into the Android runtime**.

Reviewed project: https://universe.roboflow.com/space307/chart-ct0xd

## What the public project actually contains

- Task: object detection, not instance segmentation.
- Published model: YOLOv10x.
- The model page identifies dataset version 31 as its training dataset (1,125 images).
- The project currently reports 2,365 images across 40 dataset versions; the latest listed version is v43.
- Seven classes: `bars`, `candlestick`, `haikenashi`, `linear`, `linePrice`, `stop_loss_add_button`, and `take_profit_add_button`.
- The project page reports CC BY 4.0 for the dataset/project.

The published class list and task do not establish that each individual candle has its own annotation. They also do not provide instance masks or explicit body-top, body-bottom, upper-wick, and lower-wick keypoints. The model must therefore not be treated as an OHLC geometry extractor.

## What it can contribute

Use it as an independent **chart-layout and chart-element eye**:

1. Detect evidence of candlestick, Heikin-Ashi, bar, or line-chart presentation.
2. Locate broad chart-related regions and visible UI elements represented by its classes.
3. Flag likely stop-loss/take-profit drawing controls or overlays so other stages can avoid confusing UI with price geometry.
4. Provide an independent signal to the image-type gate.

Do not let this eye determine candle count, candle direction, body bounds, wick endpoints, BOS/CHoCH, or support/resistance by itself.

## Licensing and deployment blockers

The dataset page advertises CC BY 4.0. That statement must not be conflated with the license of the YOLOv10 implementation or with permission to redistribute a particular checkpoint. Roboflow's model licensing documentation lists YOLOv10 under AGPL-3.0. Before shipping the published model or its implementation in CHARTROO, verify the exact checkpoint terms and the app's licensing obligations.

The public model page demonstrates inference through Roboflow's hosted API and an API key. That hosted path is not acceptable for CHARTROO's on-device, no-paid-API requirement. No local checkpoint was supplied by the project page content inspected in this audit, so an offline Android eye cannot honestly be claimed yet.

Required before runtime integration:
- obtain the exact model checkpoint and its model-specific license/redistribution terms;
- confirm local inference is possible without Roboflow API calls or credentials;
- export to ONNX or another supported Android format and verify output decoding;
- inspect the actual annotation files to establish whether `candlestick` means individual candles or a larger region;
- benchmark the model on the held-out CHARTROO screenshots and hard negatives.

## Three-eye design for CHARTROO

The intended independent visual evidence sources are:

- **Eye 1 — existing pixel-geometry recognizer:** current CandleVisionEngine / ChartVisionEngine path. It provides source-pixel candle candidates and geometry; its known baseline weaknesses remain unresolved.
- **Eye 2 — RF-DETR-Seg-2XLarge:** candidate candle-instance segmentation eye. It must be fine-tuned on per-candle masks before it can be trusted for candles.
- **Eye 3 — Space307 chart detector (YOLOv10x):** chart-type/layout and UI-element detector only, subject to the licensing and offline-checkpoint gates above.

The three eyes must run independently on the same single input image. A fusion stage must preserve each eye's raw result and disagreement; it must not use a simple majority vote. Eye 3 is not a peer for pixel-accurate candle geometry. If the image-type or candle-geometry evidence conflicts, the system abstains and does not create market-structure zones.

`PriceMovementEngine` remains a downstream interpreter of validated geometry, not a fourth visual eye. The line-chart path must remain separate and must not be used to manufacture candle evidence.

## Current proof status

The Space307 eye has been audited at the public project/model-card level only. No weights have been downloaded, no local inference has been run, no Android code has been changed, and no accuracy claim is made. It is recorded as Eye 3 in the experimental architecture, pending the blockers above.
