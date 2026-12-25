# RF-DETR-Seg-2XLarge: isolated four-chart zero-shot evaluation

Date: 2026-12-25  
Branch: `vision-next/rf-detr-candle-proof`  
Model: `RF-DETR-Seg-2XLarge` with the package's published COCO-pretrained weights  
Inference threshold: `0.25`

## Scope

This run passed each of the four held-out real screenshots directly to RF-DETR-Seg-2XLarge. No Space307 detector, auxiliary vision model, model ensemble, candle postprocessor, or chart-analysis engine participated in inference. The test is zero-shot: the checkpoint has not been fine-tuned on financial charts or candlestick instances.

## Results

| Image | Size | Detections | Masks | Class ID | Confidence | Mask pixels | Mask / image |
|---|---:|---:|---:|---:|---:|---:|---:|
| `BTCUSDT.P_2026-11-27_20-20-30.png` | 994×647 | 1 | 1 | 7 | 0.6079 | 571,476 | 88.9% |
| `BTCUSDT.P_2026-12-25_13-47-43.png` | 1195×708 | 1 | 1 | 7 | 0.5200 | 741,502 | 87.6% |
| `BTCUSDT.P_2026-12-25_14-04-12.png` | 1195×708 | 1 | 1 | 7 | 0.4737 | 746,085 | 88.2% |
| `btc_chart_test.png` | 1195×708 | 1 | 1 | 7 | 0.3635 | 759,974 | 89.8% |

Inference time was approximately 2.18–2.39 seconds per image on the GitHub runner. In all four cases, the predicted bounding box covered nearly the entire chart image and the single mask covered approximately 88–90% of the image. These are not individual candlestick instances.

## Decision

**FAIL for candlestick vision / NOT APPROVED for CHARTROO integration.**

The run proves that the pretrained checkpoint loads and executes, but it does not demonstrate candle detection. Its four broad, single-instance masks are unusable for candle counting, body/wick geometry, or downstream market-structure analysis. Confidence values do not change this conclusion.

Do not integrate this checkpoint as the chart-reading eye in its current zero-shot state. Keep it only as the selected segmentation architecture candidate for a future candle-specific fine-tuning experiment. Re-evaluate only after training on properly annotated financial-chart images and passing a held-out real-chart test with per-candle masks and geometry checks.

## Artifact

GitHub Actions run #18: https://github.com/ferizippooooo-hash/Farsheed-chart/actions/runs/51791374619  
Artifact: `rfdetr-2xlarge-real-chart-smoke` (four overlay images and `smoke-report.json`).
