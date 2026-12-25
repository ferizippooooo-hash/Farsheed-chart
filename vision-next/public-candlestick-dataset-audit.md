# Public Dataset Audit — CHARTROO Vision Next

Audit date: 2026-12-25  
Target branch: vision-next/rf-detr-candle-proof

## Executive decision

No audited public source in this pass provides a large, clearly documented collection of financial chart screenshots with instance-level masks for every individual candlestick plus separate body and wick geometry. Do not treat chart-level boxes, pattern boxes, image-level labels, or generic object masks as candle-instance ground truth.

Use public data in three distinct roles:
1. Auxiliary chart-domain exposure and chart-type/layout learning where the labels genuinely match.
2. Controlled geometry pretraining from OHLC-rendered charts with exact masks generated from the renderer. These are synthetic/rendered samples and must never be reported as real-world validation.
3. Real screenshot evaluation and fine-tuning using a small, deliberately diverse, consented/appropriately licensed real-chart set. The four existing CHARTROO screenshots remain held-out candidates until pixel-level ground truth is prepared.

## Audited sources

| Source | Size / labels | License | What it can do | What it cannot prove |
|---|---|---|---|---|
| [SP500-Chart-Dataset (Hugging Face)](https://huggingface.co/datasets/sogosonnet/SP500-Chart-Dataset) | 1,374,694 chart images; six forward-return classes; 501 US stocks; 20-day windows; images include OHLCV, moving averages and Bollinger bands | CC BY 4.0 | Large-scale chart appearance exposure; candidate source for renderer-aligned candle masks if source OHLC and rendering pipeline are reproducible | Existing labels do not identify candles, bodies, or wicks. Not direct segmentation supervision. Images are generated with mplfinance, not arbitrary TradingView screenshots. |
| [SP500-Chart-Dataset generation repository](https://github.com/JaehyunAhn/SP500-Chart-Dataset) | Image-generation pipeline and associated data workflow | Code MIT; dataset CC BY 4.0 per project documentation | Investigate reproducible OHLC-to-image generation and exact synthetic masks from known plot geometry | Must verify data availability, image-to-OHLC correspondence, renderer version and label alignment before use. |
| [Space307 Chart (Roboflow Universe)](https://universe.roboflow.com/space307/chart-ct0xd) | 2,365 images; 7 classes: bars, candlestick, haikenashi, linear, linePrice, stop_loss_add_button, take_profit_add_button | CC BY 4.0 | Auxiliary chart-style/layout/UI detector after auditing annotation semantics; useful negative/style examples | Object-detection boxes are not per-candle masks. The candlestick class may denote a chart region/style rather than individual candles. Inspect exported labels before training. |
| [Chart Info YOLO (Hugging Face)](https://huggingface.co/datasets/StephanAkkerman/chart-info-yolo) | Under 1K screenshots; boxes for symbol title and last-price pill | Apache 2.0 | Auxiliary detection of chart title and right-axis last-price UI | Not candle segmentation; sample is limited and labels are UI-only. |
| [Synthetic Chart Patterns (Hugging Face)](https://huggingface.co/datasets/sfwef3/synthetic-chart-patterns) | 50,000 synthetic images; 11 chart-pattern bounding-box classes | CC0 1.0 | Optional pattern/layout negatives and pattern-region experiments | Synthetic pattern boxes are not candle masks or proof of candle recognition on real screenshots. |
| [Traderbot chart dataset (Roboflow)](https://universe.roboflow.com/chart-annotation-2/traderbot-a3qdc) | 98 images; one class, Candlestick-chart | CC BY 4.0 | Potential chart-vs-non-chart gate examples after inspecting all annotations | A single chart-level box does not label individual candle instances. Too small for the candle engine. |
| [NVIDIA Synthetic Charts V1](https://huggingface.co/datasets/nvidia/Synthetic-Charts-V1) | 9.98M synthetic chart/annotation pairs; block boxes/classes/text across multiple chart types | CC BY 4.0 | Broad chart-document and OCR/layout pretraining; possible chart-type gate support | Documented targets are chart blocks/text, not per-candle masks. It is not a candlestick segmentation dataset. |

## Important exclusions and cautions

- Roboflow search results for the generic word candle are dominated by wax-candle photographs and unrelated household objects. They are not financial candlestick charts.
- The public Space307 YOLOv10x model is not adopted as the CHARTROO model. The project dataset's current version and the model's training version differ; the model is also AGPL-3.0 according to its model listing. The dataset may be used under its own CC BY 4.0 terms with attribution, subject to checking the exported version and annotation details.
- The SP500 dataset's large size is attractive, but its six labels describe future returns, not visual candle geometry. Do not train the segmentation head against those labels.
- NVIDIA Synthetic Charts V1 is very large, but its documented annotation schema is block boxes/classes/text. It does not solve instance-level candle segmentation.

## Recommended practical path (minimize user uploads)

### Track A — build exact-mask rendered training data
1. Inspect the SP500 generation repository and determine whether each image can be deterministically paired with its OHLC window and renderer settings.
2. If reproducible, regenerate chart images from OHLC with a controlled renderer and emit a mask for every candle instance, plus body rectangle and upper/lower wick endpoints directly from known candle coordinates.
3. Vary candle widths, gaps, zoom, chart dimensions, dark/light themes, bullish/bearish palettes, low-body/doji cases, long wicks, partial clipping, overlays and axis margins.
4. Tag these samples explicitly as rendered_synthetic; they are geometry pretraining only.

### Track B — real-world screenshot adaptation
1. Use public real chart screenshots only where redistribution and annotation rights are clear.
2. Start with a small pilot set (roughly 30–60 diverse screenshots), not hundreds of user uploads.
3. Use a human-in-the-loop annotation tool (CVAT or Label Studio) for per-candle polygons and body/wick keypoints. Existing zero-shot RF-DETR masks are not usable as pseudo-labels: the recorded smoke test produced one giant image mask per screenshot.
4. Add hard negatives: educational candle grids, unrelated photos with red/green shapes, indicator panels, drawn zones, order tools, price-axis pills and screenshots containing faces/text.
5. Keep the four existing CHARTROO screenshots out of training until the first model and annotation protocol are frozen; annotate them as a held-out evaluation set.

### Track C — training and acceptance
- Continue with RF-DETR-Seg-2XLarge as the selected primary instance-segmentation candidate, but compare it against a lighter RF-DETR-Seg variant on the same frozen evaluation split before committing to deployment.
- Train/fine-tune only on a CUDA-capable GPU. GitHub CPU CI is for validators, preprocessing checks and inference smoke tests, not model training.
- Report separately: candle instance precision/recall, count absolute error, mask IoU, body-boundary error, wick-endpoint error, chart-vs-non-chart false acceptance, and unsupported-style rejection.
- Synthetic metrics and real-screenshot metrics must never be merged into one headline score.
- No structural analysis or zone drawing is allowed when the candle geometry gate fails.

## Immediate next engineering tasks
1. Inspect and, if practical, download a small sample of SP500 images plus metadata/source pipeline; verify exact OHLC/image pairing before generating masks.
2. Inspect Space307 exported annotations and image samples to determine whether candlestick means chart-level or instance-level.
3. Add a reproducible OHLC chart renderer that emits both RGB images and COCO polygon masks/keypoints, with unit tests for pixel alignment.
4. Add a data manifest recording source URL, license, attribution, source split, renderer parameters, and whether each item is synthetic or real.
5. Do not start a long GPU run until the first dataset passes the mask validator and visual overlay review.

## Attribution

When using the SP500 dataset, retain CC BY 4.0 attribution to Jaehyun Ahn and the dataset URL. For Space307 and other CC BY 4.0 sources, retain creator/project attribution and license notices with the exact downloaded version. Preserve each dataset's own license separately; do not imply that dataset licenses change the license of CHARTROO code or model weights.