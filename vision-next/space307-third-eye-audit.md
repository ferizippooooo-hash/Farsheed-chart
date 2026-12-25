# Space307 Chart Detector — Third-Eye Audit

Status: **dataset accepted as an auxiliary chart-layout research source; the
RF-DETR-Large training pipeline is implemented but not yet trained or validated
on Space307 data. It is not integrated into Android.**

Reviewed project: https://universe.roboflow.com/space307/chart-ct0xd

## What the public project contains

- Task: object detection, not instance segmentation.
- Published model: YOLOv10x, trained on dataset version 31 (1,125 images).
- The project reports 2,365 images across 40 dataset versions; the latest
  reviewed version is v43.
- Seven classes: `bars`, `candlestick`, `haikenashi`, `linear`,
  `linePrice`, `stop_loss_add_button`, and `take_profit_add_button`.
- The dataset/project page displays CC BY 4.0.
- v43 is used as the intended data source for a separately trained
  **RF-DETR-Large** detector. The published YOLOv10x weights are not used.

The class list and task do not establish that each individual candle has its
own annotation. The dataset does not provide instance masks or explicit
body-top, body-bottom, upper-wick, and lower-wick keypoints. The detector must
not be treated as an OHLC geometry extractor.

## Intended contribution

Use this eye only as an independent **chart-layout and chart-element detector**:

1. Detect evidence of candlestick, Heikin-Ashi, bar, or line-chart presentation.
2. Locate broad chart-related regions and visible UI elements represented by
   its classes.
3. Flag likely stop-loss/take-profit drawing controls or overlays so other
   stages can avoid confusing UI with price geometry.
4. Provide an independent signal to the image-type gate.

Do not let this eye determine candle count, candle direction, body bounds, wick
endpoints, BOS/CHoCH, or support/resistance by itself.

## Licensing and deployment

The dataset page advertises CC BY 4.0. Preserve creator attribution and the
license notice when redistributing the dataset or adaptations. This dataset
license is separate from the license of the published YOLOv10x implementation
and weights. The published YOLOv10x model is not used in this pipeline.

The replacement model is RF-DETR-Large. Its Apache-2.0 licensing does not
remove the obligation to comply with the dataset's CC BY 4.0 attribution terms.
The training downloader uses a Roboflow API key only for one-time dataset
acquisition; the key is not embedded in CHARTROO and is not required for local
inference.

## Implemented pipeline

- `download_space307_dataset.py` downloads v43 in COCO detection format.
- `validate_detection_dataset.py` checks the train/valid/test COCO structure,
  expected chart classes, image files and dimensions, bounding boxes, IDs, and
  cross-split duplicate image content.
- `train_space307_eye.py` fine-tunes RF-DETR-Large on CUDA, evaluates the
  explicit test split, and requests ONNX export.

The pipeline code has not yet been proven against the actual downloaded v43
archive. The next acceptance gate is to download v43, inspect its exact
annotation schema and class distribution, run the validator, train on CUDA,
and evaluate on the untouched test split. Do not claim a trained or accurate
Eye 3 before those steps complete.

## Three-eye design

- **Eye 1 — existing pixel-geometry recognizer:** current CandleVisionEngine /
  ChartVisionEngine path. Its known baseline weaknesses remain unresolved.
- **Eye 2 — RF-DETR-Seg-2XLarge:** candidate candle-instance segmentation eye.
  It must be fine-tuned on per-candle masks before it can be trusted.
- **Eye 3 — Space307-trained RF-DETR-Large:** auxiliary chart-layout and
  UI-element detector only. It is not a peer for pixel-accurate candle geometry.

All eyes must process the same single input image independently. A future
fusion stage must preserve each eye's raw result and disagreement; it must not
use a simple majority vote. If image-type or candle-geometry evidence
conflicts, the system abstains and does not create market-structure zones.

`PriceMovementEngine` remains a downstream interpreter of validated geometry,
not a fourth visual eye. The line-chart path must remain separate and must not
manufacture candle evidence.

## Proof status

The dataset and model-card audit is complete at the public-project level. The
downloaded archive, annotation compatibility, trained weights, local inference,
ONNX decoding, Android runtime and accuracy are **not yet verified**.
