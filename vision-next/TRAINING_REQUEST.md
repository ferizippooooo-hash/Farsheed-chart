# CHARTROO Eye 2 training request

Explicitly request the first CUDA fine-tuning pilot.

- Source validation run: 51813404827
- Dataset artifact: rfdetr-2xlarge-real-chart-smoke
- Dataset folder after download: combined-candle-dataset
- Model: RF-DETR-Seg-2XLarge
- Epochs: 1 (technical pilot only)
- Batch size: 1
- Gradient accumulation: 16
- Resolution: 768
- GPU runner labels: self-hosted, linux, x64, gpu

This request does not approve the checkpoint for real-chart use. Review the
training logs, validation metrics, checkpoint integrity, GPU memory and
throughput before deciding whether to resume for more epochs.
