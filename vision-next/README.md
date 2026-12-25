# CHARTROO Vision Next

This directory contains an isolated research pipeline for CHARTROO's three-eye
vision architecture. The primary candle-segmentation candidate is
**RF-DETR-Seg-2XLarge**, intended to be fine-tuned for individual candlestick
instance masks.

It is deliberately separate from the Android application. Nothing here changes
`CandleVisionEngine`, `ChartVisionEngine`, the production UI, or the `main`
branch.

## Three-eye architecture

1. **Eye 1 — existing pixel geometry:** the current CandleVisionEngine /
   ChartVisionEngine path. Its known real-chart baseline weaknesses remain
   unresolved.
2. **Eye 2 — RF-DETR-Seg-2XLarge:** candidate candle-instance segmentation.
   COCO weights are only a runtime smoke test; the model must be fine-tuned on
   per-candle masks before candle outputs can be trusted.
3. **Eye 3 — Space307-trained RF-DETR-Large:** candidate chart-layout and UI
   element detector, trained from Space307 v43 bounding-box annotations. It is
   not a candle-instance segmentation model and cannot provide exact candle
   geometry. No trained checkpoint or Android integration exists yet.

The three eyes are intended to run independently on the same single image. A
future fusion stage must preserve disagreements and abstain when evidence
conflicts; it must not use a naive majority vote. Eye 3 is not a source of
precise candle geometry. `PriceMovementEngine` remains a downstream
interpreter, not a visual eye.

## What is implemented

- A COCO instance-segmentation dataset validator for Eye 2.
- A training entry point for RF-DETR-Seg-2XLarge.
- A pretrained-checkpoint inference smoke test that writes per-image JSON and
  mask-overlay PNG artifacts.
- A COCO bounding-box dataset validator and downloader for Space307 v43.
- A separate RF-DETR-Large training entry point for the auxiliary chart-layout
  eye.
- A branch-specific GitHub Actions workflow for CPU validation and inference
  smoke testing.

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
- `space307/chart-ct0xd` v43 is an object-detection dataset with bounding-box
  labels; it does not provide per-candle masks or body/wick keypoints.

Do not pass Space307 detection annotations to the Eye 2 segmentation training
script. Keep chart-layout detection and candle segmentation as separate tasks.

## Environment

Use Python 3.11. Fine-tuning requires a CUDA-capable NVIDIA GPU. The 2XLarge
variant is large; training on a CPU-only GitHub runner is not an acceptable
substitute for a real GPU run.

Install inference/smoke-test dependencies:

```bash
python -m pip install -r vision-next/requirements-smoke.txt
```

Install Eye 2 training dependencies separately:

```bash
python -m pip install -r vision-next/requirements-train.txt
```

Install the Space307 downloader dependency only when downloading the public
dataset:

```bash
python -m pip install -r vision-next/requirements-dataset.txt
```

## Eye 2 dataset layout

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
pattern grid as a continuous chart.

Validate:

```bash
python vision-next/validate_dataset.py --dataset-dir /path/to/dataset
```

Train only after independent annotation and validation:

```bash
CHARTROO_DATASET_DIR=/path/to/dataset \
CHARTROO_OUTPUT_DIR=artifacts/rfdetr-seg-2xlarge \
python vision-next/train.py
```

The training entry point refuses to run without CUDA. It starts conservatively
with batch size 1, gradient accumulation 16 and constructor-level gradient
checkpointing. These are starting settings, not a promise that every GPU has
enough memory. Keep validation and test splits separate; do not tune against
the held-out CHARTROO screenshots.

## Eye 3 Space307 dataset and training

The downloader uses `ROBOFLOW_API_KEY` only for the one-time public dataset
download. Never commit the key or place it in the Android app:

```bash
python vision-next/download_space307_dataset.py \
  --version 43 \
  --output datasets/space307-v43
```

The downloaded dataset is a multi-class COCO **bounding-box detection** dataset.
Validate it before training:

```bash
python vision-next/validate_detection_dataset.py \
  --dataset-dir datasets/space307-v43
```

Train Eye 3 on CUDA:

```bash
CHARTROO_SPACE307_DATASET=datasets/space307-v43 \
CHARTROO_SPACE307_OUTPUT=artifacts/space307-rfdetr-large \
python vision-next/train_space307_eye.py
```

The script evaluates the explicit test split and exports ONNX after training.
The Space307 annotations are licensed CC BY 4.0; preserve attribution and the
license notice. See [the dataset audit](space307-third-eye-audit.md) and
[attribution record](SPACE307_ATTRIBUTION.txt).

## Pretrained model smoke test

The branch-specific GitHub workflow downloads the COCO-pretrained 2XLarge
checkpoint and runs it against the four real screenshots. This verifies that
the selected package, checkpoint, image path, prediction call and segmentation
mask output execute end-to-end. Since COCO is not trained for candlestick
recognition, these zero-shot outputs are **runtime smoke-test results only**,
not a candle-accuracy test.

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

ONNX is the first portable export candidate, but it must be tested with the
actual Android runtime, operator coverage and numerical parity. TFLite/LiteRT
and ExecuTorch remain options only after conversion and device tests pass.


## Controlled OHLC renderer (synthetic geometry data)

A deterministic Pillow-based renderer can create controlled chart images and
COCO instance masks directly from an OHLC CSV. It emits separate polygon
components for each candle's body and visible upper/lower wick, plus explicit
body bounding boxes and wick endpoint coordinates. This is a geometry-data
generator, not a real-screenshot substitute.

Input CSV columns: Open, High, Low, Close (case-insensitive). Example:

```bash
python vision-next/render_ohlc_dataset.py \
  --csv /path/to/ohlc.csv \
  --output datasets/rendered-ohlc-pilot \
  --window 80
python vision-next/validate_dataset.py \
  --dataset-dir datasets/rendered-ohlc-pilot
```

The renderer partitions chronological, non-overlapping windows into train,
valid and test. It varies palette, plot margins, candle width/gap, horizontal
and vertical grid density, and optional right-axis labels across deterministic
per-image style seeds. It records source CSV hash, source row ranges, style
metadata and a `rendered_synthetic` marker. Do not mix these results with real
screenshot metrics. The generated polygons encode the renderer's exact pixel
geometry; they do not teach robustness to arbitrary chart-platform UI,
anti-aliasing, overlays or screenshot artifacts. Those require separately
annotated real screenshots.


## Real-market OHLC pilot source

The research workflow downloads November 2026 Spot klines for **BTCUSDT,
ETHUSDT, BNBUSDT and SOLUSDT**, at **1-minute and 15-minute** intervals, from
Binance Public Data. The downloader verifies every archive SHA-256 using
Binance's companion `.CHECKSUM` file, extracts OHLC fields, and writes the
normalized CSV schema consumed by the renderer. Each asset/interval source is
rendered into its own chronological, non-overlapping 80-candle train/valid/test
dataset and checked by the strict COCO validator.

Source documentation: [Binance Public Data](https://github.com/binance/binance-public-data).
The resulting images are still **renderer-generated synthetic chart images**:
they use real market OHLC values but are not screenshots of TradingView or other
chart platforms. They are useful for controlled geometry learning only and must
not be counted as real-screenshot validation. Preserve the source archive hash
and manifest in the generated artifact.


## Independent mask-geometry audit and hard negatives

`vision-next/tests/test_raster_consistency.py` independently rasterizes
each COCO rectangle using pixel-center inclusion and compares it with a mask
reconstructed from the exported body bounding box and wick endpoints. It also
checks per-instance area and overlap between neighboring candle masks. This is
an independent consistency check of the renderer's geometry contract; it is
not an external review of every rendered pixel or a real-chart accuracy test.

`vision-next/render_negative_dataset.py` creates three controlled negative
families with empty candle annotations: disconnected educational pattern
cards, dashboard/UI mockups and abstract graphic compositions. These are
synthetic hard negatives only. Real photographs, real educational screenshots
and actual trading-platform UI captures still need separately sourced and
reviewed negative examples before deployment.

The branch workflow now expands the Binance OHLC matrix to four symbols
(BTCUSDT, ETHUSDT, BNBUSDT, SOLUSDT), two months (October and November 2026)
and six intervals (1m, 3m, 5m, 15m, 1h, 4h). It uses 80-candle windows except
for 4h data, which uses 40-candle windows so each monthly source has enough
non-overlapping windows to populate all three splits. Every resulting chart image is
still renderer-generated; the source candles are market OHLC data, not
platform screenshots. The workflow also validates and archives the synthetic
hard-negative splits and runs the independent raster tests.

## Chronological multi-month training-data build

The CI pipeline now downloads Binance Spot OHLC archives for **June through November 2026** across BTCUSDT, ETHUSDT, BNBUSDT and SOLUSDT at 1m, 3m, 5m, 15m, 1h and 4h. Monthly CSVs are combined oldest-to-newest before rendering. The train/valid/test split is therefore chronological across the complete six-month series for each symbol/timeframe, rather than being independently repeated inside every month (which would allow later-month training examples to coexist with earlier-month test examples).

The `combine_ohlc_csv.py` utility records each monthly source hash, row count and combined row range. The downloader preserves Binance OpenTime alongside OHLC. The combiner verifies that OpenTime is strictly increasing across every row and month boundary, rejects duplicate or out-of-order rows, and records each monthly source hash, row count and combined row range. The renderer ignores the timestamp column while retaining exact OHLC values.

The `merge_coco_datasets.py` utility combines all positive per-candle datasets with empty-annotation negative images into one COCO dataset accepted by the Eye 2 validator. Only dashboard/UI and abstract-graphic negatives are included in the segmentation dataset. Disconnected candle-pattern cards are deliberately reserved for a future chart-type gate: labeling their illustrated candles as background for the candle segmenter could teach the wrong visual rule.

The merged dataset is still entirely synthetic imagery, despite using real Binance market OHLC values. It is suitable for controlled pretraining and geometry checks, not as evidence of real-screenshot robustness. The four held-out CHARTROO screenshots remain untouched evaluation candidates. No training run or Android integration is authorized by a green CI result.


## Hard-negative expansion and balance gate

The negative generator now creates four distinct synthetic families: disconnected
pattern cards (reserved for a separate chart-type gate), dashboard/watchlist UI,
abstract graphic clutter, and non-candlestick statistical plots (line, ordinary
bar, horizontal-bar and scatter charts). The segmentation merge includes only
the latter three families; educational pattern cards remain excluded so their
illustrated candles are not incorrectly taught as background.

The ordinary push-validation job creates a small 100-example-per-family smoke set. The optional full workflow, started manually, creates 900 examples per family per split. The merge deterministically
samples negatives to target a 15% negative-image fraction in each of train,
validation and test (accepted range 14–16%). This avoids the earlier imbalance
where training had roughly 11% negatives but validation/test had about 36%.
The audit fails if any split falls outside the target range. These negatives
remain synthetic and do not replace real photographs, platform screenshots,
or manually annotated real-chart negatives. These negatives remain synthetic;
they do not replace real photographs, real platform screenshots, or manually
annotated real-chart negatives.


## Free GPU pilot (Kaggle first, Colab fallback)

A ready-to-upload Kaggle notebook is available at
[`vision-next/kaggle_free_gpu_pilot.ipynb`](kaggle_free_gpu_pilot.ipynb).
It builds a smaller chronological pilot from public Binance OHLC archives
(BTCUSDT and ETHUSDT, 1m and 15m, June-November 2026), generates the same
segmentation-safe synthetic negatives, validates the merged COCO dataset and
attempts a one-epoch RF-DETR-Seg-2XLarge pilot on a free Kaggle GPU.

Kaggle's free accelerator is quota-limited and may be queued or unavailable.
The notebook does not pay for compute, does not request billing credentials,
and does not silently fall back to CPU or a different model. If the selected
GPU cannot fit the 2XLarge model, the run should stop with an explicit error;
record that result before deciding whether a smaller segmentation model needs
a separate, evidence-based evaluation. The output checkpoint and
`training-metadata.json` must be downloaded from the Kaggle notebook output
and reviewed before any further training.

To use it: create a Kaggle Notebook, upload this .ipynb, enable Internet and
Settings > Accelerator > GPU, then run cells in order. The notebook requires
no Roboflow API key because it uses the public Binance archives and the
repository's existing renderers. Colab is a fallback only; its free GPU
availability and usage limits are dynamic and not guaranteed.

The self-hosted GitHub GPU workflow is now manual-only and is not triggered by
ordinary pushes. It remains available for a future owner-managed GPU runner;
no paid cloud runner is provisioned. The previously queued run may remain
queued until GitHub cancels it or a matching self-hosted runner appears.

## GPU fine-tuning workflow

A separate manual workflow, `.github/workflows/vision-next-train.yml`, downloads
the audited merged dataset artifact from a successful validation run and
fine-tunes Eye 2. It is intentionally **workflow_dispatch-only** and requires an
owner-managed self-hosted Linux x64 runner carrying the `gpu` label, with a
working NVIDIA driver and CUDA-enabled PyTorch. The workflow never substitutes
a CPU runner for training.

The initial request is deliberately a **one-epoch technical pilot** from the
successful validation artifact (run `51813404827`), with batch size 1 and
gradient accumulation 16. It records throughput, memory use, validation
metrics and checkpoint integrity before committing to a long multi-epoch run.
Further training should resume from a verified checkpoint after reviewing the
pilot rather than blindly launching dozens of epochs. The job validates the
downloaded artifact again, records GPU/runtime and dataset provenance in
`training-metadata.json`, and uploads checkpoints plus logs as an artifact.
The default 30-epoch ceiling is an initial fine-tuning budget for a dataset
larger than 10,000 images; early stopping is enabled. It is not a claim that
training has already run or that the resulting checkpoint is accurate.

The workflow remains queued until a matching GPU runner is online. No cloud
GPU is provisioned automatically and no paid compute is started by a push.
The initial dataset is synthetic rendered imagery derived from real OHLC
values. A completed training job therefore establishes only a trained
synthetic-domain candidate. It does **not** approve real-chart accuracy,
non-chart rejection, or Android deployment. Those require a separately
annotated real-screenshot benchmark and the deployment gate above.


## Free GPU training route (Colab)

A self-contained notebook is provided at [CHARTROO-free-GPU-training.ipynb](CHARTROO-free-GPU-training.ipynb). Open it with [Google Colab](https://colab.research.google.com/github/ferizippooooo-hash/Farsheed-chart/blob/vision-next/rf-detr-candle-proof/vision-next/CHARTROO-free-GPU-training.ipynb). It embeds the complete data-preparation scripts and runs Python syntax checks plus a small end-to-end pipeline smoke test during setup.

Preparation and dataset validation can run on a CPU runtime; only model fine-tuning requires a free CUDA GPU. The pilot combines four symbols and six timeframes over June–November 2026. To reduce Drive I/O and memory pressure, the merge selects at most **200 evenly spaced images per symbol/timeframe per split**, and targets a 9% negative-image fraction. COCO parsing, rendering, merging, validation and balance auditing use streaming/chunked operations. Completed merge splits are fingerprinted so a disconnected Colab runtime can reuse them on the next attempt.

After a Runtime restart, rerun the setup cell to remount Drive and restore the embedded scripts. If the 24 Stage 2 dataset manifests already exist, go directly to the Stage 3 cell; it rebuilds its input list from Drive and does not require rerunning Stage 2. Do not delete the previous artifacts: this pilot writes the merged dataset and checkpoint to separate `pilot200` folders.

The notebook's first training run is a one-epoch technical pilot on renderer-generated charts from real OHLC values. It is not proof of performance on real TradingView screenshots and is not approved for Android integration. A separately annotated real-screenshot benchmark remains mandatory. GPU availability and free-tier quotas are controlled by Colab and are not guaranteed. Never enable a paid plan for this project.
