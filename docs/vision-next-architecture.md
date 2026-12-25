# CHARTROO Vision Next — Locked Model Selection and Proof Gate

Status: **experimental branch only**. This decision does not replace or modify the production vision engines.

## Locked primary model

**RF-DETR-Seg-2XLarge (instance segmentation), fine-tuned specifically for CHARTROO financial-chart screenshots.**

Do not use RF-DETR Nano as the primary quality target. Nano is an edge-speed variant; this project prioritizes dependable candle recognition over minimizing model size. The 2XLarge segmentation checkpoint is selected because it is the highest-resolution RF-DETR segmentation variant in the documented family (768 px input, 192×192 mask grid, 38.6M parameters; Apache 2.0). Its published COCO mask AP is 49.7. These are general benchmark figures, not promised candlestick accuracy.

Official references:
- Model family, sizes, benchmarks and licenses: https://rfdetr.roboflow.com/latest/learn/run/segmentation/
- Export to Android/edge formats: https://rfdetr.roboflow.com/latest/exports/basics/
- Segmentation masks and architecture: https://rfdetr.roboflow.com/latest/learn/how-it-works/
- Android ONNX Runtime NNAPI requirements: https://onnxruntime.ai/docs/execution-providers/NNAPI-ExecutionProvider.html

## Why segmentation, not just bounding boxes

A box around a candle is insufficient for exact OHLC-like geometry. The model must return an instance mask for each candle. A separate deterministic geometry stage then estimates:
- candle horizontal extent and center;
- body top and bottom;
- upper and lower wick endpoints;
- direction only when pixel evidence supports it.

If body/wick separation is not supported by the mask and source pixels, geometry remains unresolved. Never invent open/close coordinates from a box center.

## Complete vision system (not one magic model)

The selected segmentation model is the primary visual recognizer. A reliable complete system also needs explicit validation stages:

1. **Image-type gate:** classify continuous chart, educational/disconnected candle examples, non-chart, or uncertain. Reject non-chart and disconnected examples before market analysis.
2. **RF-DETR-Seg-2XLarge:** detect and instance-segment individual candles, fine-tuned on real financial screenshots.
3. **High-resolution tiled inference:** use overlapping tiles, map masks back to original coordinates, and merge duplicate detections. Do not downscale the entire screenshot so far that narrow candles disappear.
4. **Pixel geometry refinement:** recover body and wick endpoints from the original pixels inside each instance mask.
5. **Chart-sequence validation:** validate spacing, continuity, repeated candle geometry, and effective plot coverage. Never accept a few colored rectangles as proof of a chart.
6. **Analysis gate:** market structure and zones run only when the full effective candle sequence passes the reliability checks.

A vision-language model may later assist with semantic explanation or OCR context, but it must not be the authority for candle counting or pixel-accurate OHLC geometry. Those are measured from segmentation masks and source pixels.

## Deployment strategy

- Train and validate the model independently of the Android app first.
- Export the fine-tuned model to LiteRT/TFLite and ONNX; verify operator coverage and numerical parity before selecting the Android runtime.
- Benchmark CPU and available accelerators on representative Android devices. Keep a correct CPU fallback.
- Current app minSdk is 23. ONNX Runtime's NNAPI provider requires Android 8.1+; accelerator use must therefore be optional, with CPU fallback for older supported devices.
- RF-DETR documentation lists TFLite/LiteRT as deployment targets for Android/edge. Do not assume every exported operator is supported on every Android device; run export and device tests.
- Core inference remains on-device. No paid API, Roboflow cloud inference, or Google Play Services dependency.
- Model size is not the primary constraint. Accuracy, mask quality, compatibility, latency, memory, and reliability determine acceptance.

## Dataset and annotation policy

Public datasets are candidate bootstrap sources only; inspect actual labels, provenance, and license before training:
- https://huggingface.co/datasets/StephanAkkerman/stock-charts
- https://universe.roboflow.com/space307/chart-ct0xd

The CHARTROO real screenshots remain held-out evaluation data unless explicitly reassigned. Synthetic candle renders are supplemental stress tests only, never the main quality claim.

The training/evaluation corpus must cover multiple platforms, assets, themes, resolutions, zoom levels, overlays, drawing tools, price scales, hollow/filled candles, bullish/bearish palettes, doji, tiny/medium/large bodies, and long upper/lower/both wicks. Include educational pattern grids and unrelated photographs as hard negatives.

Each image needs independently verified labels:
- image class and reject reason;
- one instance mask per real candle;
- body top/bottom and wick endpoints where visible;
- visibility/occlusion and ambiguity flags.

## Mandatory proof gate before app integration

On an untouched held-out set of genuine screenshots, report:
- candle instance precision, recall and F1;
- count error per image;
- mask IoU and localization error;
- body/wick endpoint error in original-image pixels;
- false-accept rate on non-chart and educational images;
- latency, peak memory, model size and Android device compatibility.

No confidence percentages without calibration. No tuning on the held-out set. No integration until negative-image false acceptance is low, candle precision/recall and geometry meet pre-agreed thresholds, and Android CI reproduces the results.

## Non-goals

- Do not modify `CandleVisionEngine` or `ChartVisionEngine` during model selection/training.
- Do not change `main`, merge the existing draft PR, or replace the production path.
- Do not add a cloud inference dependency.
- Do not claim COCO benchmark scores as evidence of candlestick recognition.
- Do not downgrade the chosen primary model to Nano merely to make the APK smaller before measuring the quality/runtime trade-off.
