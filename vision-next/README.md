# CHARTROO Vision Next

This directory contains an isolated research pipeline for CHARTROO's three-eye
vision architecture. The current primary candle-segmentation candidate is
**RF-DETR-Seg-2XLarge**, fine-tuned for individual candlestick instance masks.

It is deliberately separate from the Android application. Nothing here changes
`CandleVisionEngine`, `ChartVisionEngine`, the production UI, or the `main`
branch.

## Three-eye architecture

1. **Eye 1 — existing pixel geometry:** the current CandleVisionEngine /
   ChartVisionEngine path. It provides source-pixel candidates and geometry;
   its known real-chart baseline weaknesses remain unresolved.
2. **Eye 2 — RF-DETR-Seg-2XLarge:** the candidate instance-segmentation eye.
   COCO weights are only a runtime smoke test; the model must be fine-tuned on
   per-candle masks before candle outputs can be trusted.
3. **Eye 3 — Space307 chart detector (YOLOv10x):** an independently trained
   chart-layout and UI-element detector candidate. Its public project is
   bounding-box object detection, not per-candle instance segmentation. It is
   not yet integrated into Android because local checkpoint availability,
   model-specific licensing, and offline inference have not been verified.
   See [the full audit](space307-third-eye-audit.md).

The three eyes must run independently on the same single image. A future fusion
stage must preserve disagreements and abstain when evidence conflicts; it must
not use a naive majority vote. Eye 3 is not a source of precise candle geometry.
`PriceMovementEngine` remains a downstream interpreter, not a visual eye.

## What is implemented

- A COCO instance-segmentation dataset validator.
- A training entry point for RF-DETR-Seg-2XLarge.
- A pretrained-checkpoint inference smoke test that writes per-image JSON and
  mask-overlay PNG artifacts.
- A branch-specific GitHub Actions workflow for repeatable CPU smoke testing.
- A documented Space307 third-eye audit and integration gate.

## Important limits

The four screenshots in
`app/src/test/resources/real_charts/sample_01/` are **held-out evaluation
candidates**. They are not training data and currently do not have verified
per-candle instance masks or exact body/wick endpoint labels. The baseline
counts from the old engine are not ground truth.

Public datasets reviewed so far are not directly suitable as candle-mask
training data without further work:

- `StephanAkkerman/stock-charts` is an image-level chart/non-chart
  classification dataset; it does not provide per-candle masks.
- `space307/chart-ct0xd` is an object-detection dataset with bounding-box
  labels; its public model/classes do not establish that the released labels
  are instance-segmentation masks.

They may help bootstrap image-type or chart-layout recognition after the
actual annotation files and license terms are checked. Do not pass them to the
RF-DETR segmentation training script as if they contained candle masks.

## Environment

Use Python 3.11 and a CUDA-capable NVIDIA GPU for fine-tuning. The 2XLarge
variant is large; training on a CPU-only GitHub runner is not an acceptable
substitute for a real GPU run.

Install inference/smoke-test dependencies:

```bash
python -m pip install -r vision-next/requirements-smoke.txt
```

Install training dependencies in a separate environment:

```bash
python -m pip install -r vision-next/requirements-train.txt
```

## Dataset layout

Prepare a COCO instance-segmentation dataset:

```text
dataset/
  train/
    _annotations.coco.json
    *.png
  valid/
    _annotations.coco.json
    *.png
  test/
    _annotations.coco.json
    *.png
```

Each annotation must contain a polygon `segmentation` for one candle instance.
The single foreground category must be named `candlestick`. Images with no
candles may have an empty annotations array. Do not label an educational
pattern grid as a continuous chart: keep image-type classification and candle
segmentation as distinct labels/tasks.

The validator rejects split leakage (same image filename in multiple splits),
missing images, invalid polygons, out-of-bounds boxes, duplicate IDs and
missing/extra categories.

Run validation:

```bash
python vision-next/validate_dataset.py --dataset-dir /path/to/dataset
```

## Fine-tuning

Only run after the dataset is independently annotated and passes validation:

```bash
CHARTROO_DATASET_DIR=/path/to/dataset \
CHARTROO_OUTPUT_DIR=artifacts/rfdetr-seg-2xlarge \
python vision-next/train.py
```

The training entry point refuses to run without CUDA. It starts conservatively
with batch size 1, gradient accumulation 16 and gradient checkpointing; these
are starting settings, not a promise that every GPU has enough memory. Adjust
only after measuring actual VRAM use. Keep the validation and test splits
separate; do not tune against the held-out CHARTROO screenshots.

## Pretrained model smoke test

The branch-specific GitHub workflow downloads the COCO-pretrained 2XLarge
checkpoint and runs it against the four real screenshots. This verifies that
the selected package, checkpoint, image path, prediction call and segmentation
mask output execute end-to-end. Since COCO is not trained for candlestick
recognition, these zero-shot outputs are **runtime smoke-test results only**,
not a candle-accuracy test.

Local run:

```bash
python vision-next/smoke_inference.py \
  --images app/src/test/resources/real_charts/sample_01 \
  --output-dir artifacts/zero-shot-smoke
```

## Deployment gate

Do not integrate any new model into Android until a fine-tuned checkpoint
passes a genuinely annotated, untouched real-screenshot evaluation. Report
candle precision, recall, F1, count error, mask IoU, body/wick endpoint error
in original pixels, false acceptance on non-chart and educational images,
latency, peak memory and device compatibility.

The upstream TFLite conversion path is currently documented as experimental.
Prefer ONNX as the first portable export candidate, then verify the actual
Android runtime/operator coverage and numerical parity. LiteRT/TFLite remains
an option only after conversion and device tests pass.
