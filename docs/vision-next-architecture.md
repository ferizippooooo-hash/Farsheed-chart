# CHARTROO Vision Next — Architecture Decision and Proof Gate

Status: **experimental branch only**. This document does not replace or modify the production vision engines.

## Decision

The current pixel-run detector is a deterministic heuristic, not a learned visual model. Its real-chart baseline is inadequate for production use. Do not continue tuning its thresholds as the primary path.

Build a new, separately testable vision path based on a task-specific trained detector. Keep the existing engines and the recorded baseline intact until the replacement proves better on held-out real screenshots.

## Candidate model family

Evaluate **RF-DETR Nano** first, with RF-DETR Small as an accuracy/latency comparison if device budgets permit.

Reasons:
- Modern transformer-based object detection architecture with a fine-tuning workflow.
- Nano/Small detection weights and the training/inference package are Apache-2.0; preserve license and NOTICE files when redistributing.
- Google AI Edge currently documents RF-DETR Nano as an on-device object-detector option and reports a device-specific NPU benchmark. This is a feasibility lead, not a promise of performance on every Android phone.
- COCO-pretrained weights do **not** know what a candlestick is. They are only an initialization/runtime feasibility check. A CHARTROO-specific model must be trained on annotated financial-chart screenshots.

Official references:
- https://github.com/roboflow/rf-detr
- https://developers.google.com/edge/mediapipe/solutions/vision/object_detector
- https://developers.google.com/edge/mediapipe/solutions/setup_android

## Proposed inference architecture

1. **Chart / non-chart gate**
   - Classify the complete input as a continuous financial chart, non-chart, educational/disconnected candle examples, or uncertain.
   - Never accept a photo merely because a few colored rectangles resemble candles.
   - A high-confidence non-chart or educational-example result must stop candle analysis.

2. **Candle instance detector**
   - Fine-tune a detector to return one bounding box per actual candle.
   - Train with multiple chart platforms, themes, resolutions, zoom levels, overlays, annotations, and asset classes.
   - Use overlapping high-resolution tiles (with coordinate stitching and duplicate suppression) so narrow candles are not destroyed by resizing a full screenshot to a small model input.
   - Preserve uncertain detections as uncertain; do not silently convert them into valid candles.

3. **Geometry refinement**
   - Within each detected candle ROI, estimate body, upper wick, lower wick, and direction from pixel evidence.
   - A detector box alone is not proof that open/close geometry is known.
   - Return explicit unresolved geometry if body/wick separation is not supported by pixels.

4. **Chart-level validation**
   - Validate continuity, spacing, repeated candle geometry, and plausible plot layout.
   - Reject educational grids of isolated candle examples and unrelated photos.
   - Do not require symbol or timeframe text, and do not impose a timeframe whitelist.

5. **Downstream analysis**
   - Market structure and zones may run only when the complete effective candle sequence passes the reliability gate.
   - Never feed partial or low-confidence candle sequences into structure analysis.

## Runtime constraints and compatibility checks

- Core inference must remain on-device and must not require a paid API, Roboflow cloud inference, or Google Play Services.
- Current app minSdk is 23. The current MediaPipe Android setup guide specifies minSdk 28; therefore do not blindly add MediaPipe Tasks and silently break Android 6–8 support. First verify whether the selected exported model can run through a compatible bundled LiteRT/ONNX runtime at the existing minSdk. If not, document the compatibility trade-off before changing minSdk.
- Benchmark CPU first, then supported GPU/NPU delegates with a safe CPU fallback.
- Model size is not a primary blocker; measured accuracy, device compatibility, latency, memory, and reliability are.
- No production dependency or app-size increase until the model artifact and runtime path are verified.

## Dataset plan

Use public datasets only as bootstrap material, after verifying their actual labels, provenance, and license:
- FinTwit Charts / chart-recognizer source data: chart vs non-chart examples (MIT dataset card; verify original-source conditions).
- Roboflow Universe chart detection dataset: includes a `candlestick` class and is listed as CC BY 4.0; inspect annotation quality and exact export terms before use.
- Existing CHARTROO real screenshots remain a held-out evaluation set, not training data, unless explicitly reclassified later.

Public datasets found during the initial survey:
- https://huggingface.co/datasets/StephanAkkerman/stock-charts
- https://universe.roboflow.com/space307/chart-ct0xd

Do not use synthetic candle renders as the primary quality claim. Synthetic fixtures remain useful only for controlled edge-case tests.

## Required proof gate before integration

The new path must be evaluated on a held-out set of genuine screenshots from multiple platforms and chart styles. Include:
- small, medium, and large candle bodies;
- doji and near-doji bodies;
- long upper/lower/both wicks;
- hollow/filled candles and multiple bullish/bearish color palettes;
- light/dark themes;
- screenshots with indicators, drawing tools, labels, and price scales;
- educational candle-pattern grids and unrelated photographs as negative examples.

Every evaluation image must have independently verified annotations for:
- chart type / reject reason;
- candle count;
- per-candle bounding boxes;
- body top/bottom and wick endpoints where visible.

Report precision, recall, F1, count error, localization IoU, geometry error, false-accept rate on negative images, latency, and memory. Keep a fixed untouched test split. No invented confidence percentages.

**Do not integrate into the main app until**:
- negative-image false acceptance is acceptably low;
- candle recall and precision meet a pre-agreed threshold on held-out real screenshots;
- body/wick geometry is demonstrably reliable;
- the exported model runs fully on-device on the supported Android range;
- CI can reproduce the evaluation.

## Non-goals for this experiment

- Do not modify `CandleVisionEngine` or `ChartVisionEngine` on this branch as part of model exploration.
- Do not change `main`, merge the existing draft PR, or replace the production path.
- Do not add a cloud inference dependency.
- Do not claim that a COCO benchmark translates into candlestick accuracy.
