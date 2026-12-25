# CHARTROO Eye 2 — Real-Chart Pilot Plan

Status: **READY FOR DATA COLLECTION; TRAINING NOT STARTED**.

## Decision

The first practical milestone is a 100–200-image, manually verified real-chart pilot for RF-DETR-Seg-2XLarge. Do not launch a long training run before this dataset exists and passes validation.

## Why this is the next step

The COCO-pretrained zero-shot checkpoint produced one near-full-frame mask on each of the four held-out screenshots. That is a failed candle-recognition result, not a weak-but-usable baseline. Fine-tuning requires individual candle masks; the Space307 v43 bounding boxes do not provide those labels.

## Pilot deliverables

1. 100–200 distinct real chart screenshots with source/session metadata.
2. Per-candle polygon masks, one instance per visible candle.
3. Pixel-coordinate body bounds and upper/lower wick endpoints in geometry sidecars.
4. Hard-negative examples: non-chart photos, educational pattern grids, line/bar charts, UI graphics.
5. Source/session-level 70/15/15 train/valid/test split with duplicate/leakage checks.
6. Independent annotation review and a reproducible dataset validation report.

See `candle-annotation-spec.md` for the exact annotation contract.

## Model training protocol

- Candidate: RF-DETR-Seg-2XLarge, starting from the real pretrained checkpoint (never random initialization).
- Resolution: 768 initially, matching the current training entry point.
- Initial conservative configuration: batch size 1, gradient accumulation 16, 100 epochs with validation-based early stopping. Treat these as starting values; adapt only to actual GPU memory and validation behavior.
- Train only on the train split; use valid for model selection; touch test only for final evaluation.
- Preserve checkpoint, package versions, configuration, dataset manifest/hash, logs and evaluation outputs.
- Export/inference checks follow only after a trained checkpoint exists.

## Go / no-go criteria

No single universal threshold is meaningful without a verified pilot ground truth. Before training, freeze acceptance targets based on annotation quality and the product's tolerance for missed/extra candles. At minimum, the model must demonstrate:
- materially improved instance precision and recall over the current zero-shot result;
- low count error and strong exact-count rate;
- accurate mask IoU and body/wick pixel geometry;
- robust performance on tiny bodies, doji, long wicks and clutter;
- rejection of non-chart and educational-pattern images;
- repeatability on a source-disjoint test set.

If it fails a critical slice, do not integrate it; expand/rebalance the dataset or reconsider the architecture.

## Resource requirement

The existing training entry point explicitly requires CUDA. The CPU GitHub Actions workflow is for syntax, validators and smoke tests, not model training. A real GPU environment is required for the first training run. Do not expose Roboflow or other secrets in chat or commit them to the repository.

## Current blockers

- The pilot image collection and annotations do not yet exist.
- The four held-out screenshots are not ground truth and remain excluded from training.
- A CUDA training environment has not yet been provisioned.
- Space307 remains a separate auxiliary chart-layout task; it is not a substitute for per-candle masks.

## Immediate next action

Collect and annotate the first pilot batch under the specification. Once its directory is available, run the validator, inspect overlays and label distributions, then launch the GPU training job. Until then, claiming that training has started or that the eye is learning would be inaccurate.
