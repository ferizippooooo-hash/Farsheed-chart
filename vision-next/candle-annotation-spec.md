# CHARTROO Candle Annotation Specification — Pilot v1

Status: annotation protocol only. No candle dataset has been collected or trained yet.

## Scope

Create a real-image dataset for **individual candlestick instance segmentation**. This dataset is for Eye 2 (RF-DETR-Seg-2XLarge). It is not the Space307 chart-layout dataset.

The four screenshots in `app/src/test/resources/real_charts/sample_01/` remain held out. Never copy them, crop them, recolor them, or use derivatives in train/valid.

## Unit of annotation

One annotation = one visible candle instance in a continuous financial chart.

- Trace the complete visible candle silhouette: body plus upper and lower wick.
- Use one polygon mask per candle. Do not merge touching/overlapping candles into one instance.
- Include only pixels belonging to that candle. Exclude gridlines, moving averages, volume bars, crosshairs, labels, borders, and neighboring candles.
- If an overlay obscures a section, annotate only the visible candle pixels. Do not hallucinate hidden geometry.
- If two candles genuinely overlap and cannot be separated reliably, mark the instance as ambiguous in the sidecar review notes; do not fabricate a clean mask.
- Do not annotate isolated educational pattern cards as chart candles. They belong in the negative/educational validation set.

## Geometry sidecar

COCO polygons train the instance masks. For each candle, also record a separate geometry record in `geometry/<image-stem>.json` so pixel geometry can be measured independently:

- `candle_id`: stable per-image identifier.
- `body`: `x_min, y_min, x_max, y_max` in original-image pixels.
- `upper_wick_tip` and `lower_wick_tip`: pixel coordinates, nullable only when not visibly present.
- `direction`: `bullish | bearish | neutral | unknown`.
- `body_size`: `normal | small | tiny | doji`.
- `visibility`: `clear | partially_occluded | ambiguous`.

Coordinates must be measured on the original image, not on a resized training tensor. The mask remains the full candle silhouette; the sidecar is the source of truth for body/wick endpoint evaluation.

## Required coverage for the first 100–200 images

Collect varied real screenshots, not near-duplicates or many crops of the same chart:

- Platforms/layouts: at least 3 distinct chart interfaces if available.
- Themes: dark and light.
- Instruments: crypto, FX, metals, indices/stocks, and energy where available.
- Candle appearance: standard candles and Heikin-Ashi must be tracked separately in metadata; do not silently mix their interpretation.
- Density: sparse, medium, dense charts; narrow and wide candles.
- Hard cases: doji, tiny bodies, small/medium bodies with long wicks, adjacent candles, overlays, gridlines, volume panes, partial clipping, compression artifacts.
- Negative images: non-chart photos, educational candle-pattern grids, line-only charts, bar-only charts, UI panels and chart-like graphics.

Do not force equal representation if a category is genuinely unavailable. Record actual counts and gaps.

## Split policy

Split by source chart/session, not by crop:
- train: 70%
- valid: 15%
- test: 15%

All screenshots, crops, alternate resolutions, or exports derived from one source chart/session must stay in the same split. Keep the four existing CHARTROO screenshots outside all three splits as a separate held-out set until their ground truth is independently annotated.

## Quality control

- Every image receives a second-person review or a blind re-review of all masks before it enters the pilot.
- Review mask overlays at native resolution.
- Reject masks that include chart gridlines, indicators, labels, or neighboring candles.
- Verify candle count against the visible chart manually.
- Record images with zero candles as true negatives only when the image itself is a valid negative example.
- Keep an annotation change log; never silently overwrite labels.

## Pilot acceptance gates

Before training:
1. 100–200 real images collected with source/session metadata.
2. COCO polygon masks for each visible candle.
3. Geometry sidecars for body bounds and wick tips.
4. Negative/educational examples included in the image-level evaluation manifest.
5. Split leakage check passes.
6. Independent annotation review complete.

After training, report on untouched images: instance precision/recall/F1, count MAE and exact-count rate, mask IoU, body-edge error, wick-tip error in original pixels, and false acceptance rate on negative images. Report metrics by difficulty slice (tiny/doji/long-wick/overlays/theme/platform), not just one aggregate score.

## COCO training format

The existing `vision-next/validate_dataset.py` expects:

```
dataset/
  train/
    _annotations.coco.json
    image files...
  valid/
    _annotations.coco.json
    image files...
  test/
    _annotations.coco.json
    image files...
  geometry/
    per-image geometry JSON files...
```

Each split uses one foreground category named `candlestick`. Negative images may have an empty `annotations` array. The geometry sidecar is additional evaluation metadata; it does not replace COCO masks.

## Non-negotiable safeguards

- No training on the four held-out screenshots.
- No synthetic-only benchmark presented as real-world proof.
- No market-structure or zone evaluation until candle instance geometry passes.
- No Android integration based on training loss or a few attractive overlays.
