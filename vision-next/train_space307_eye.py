#!/usr/bin/env python3
"""Train the third chart-layout eye on Space307 v43 using Apache-2.0 RF-DETR-Large.

This deliberately retrains an Apache-licensed detector on the public Space307
bounding-box dataset instead of bundling the upstream YOLOv10x checkpoint
(whose AGPL-3.0 licensing is unsuitable for an unmodified closed-source app).
"""

from __future__ import annotations

import os
from pathlib import Path

import torch
from rfdetr import RFDETRLarge

from validate_detection_dataset import validate_dataset


def main() -> None:
    dataset_dir = Path(os.environ["CHARTROO_SPACE307_DATASET"]).expanduser().resolve()
    output_dir = Path(
        os.environ.get("CHARTROO_SPACE307_OUTPUT", "artifacts/space307-rfdetr-large")
    ).expanduser().resolve()

    if not torch.cuda.is_available():
        raise SystemExit(
            "GPU_REQUIRED: train the Space307 eye on CUDA. "
            "CPU runners only validate data and code."
        )

    report = validate_dataset(dataset_dir)
    print("Validated Space307 detection dataset:", report)

    model = RFDETRLarge(gradient_checkpointing=True)
    model.train(
        dataset_dir=str(dataset_dir),
        output_dir=str(output_dir),
        epochs=int(os.environ.get("CHARTROO_SPACE307_EPOCHS", "120")),
        batch_size="auto",
        grad_accum_steps=int(os.environ.get("CHARTROO_SPACE307_GRAD_ACCUM", "2")),
        resolution=640,
        lr=1e-4,
        early_stopping=True,
        early_stopping_patience=18,
        skip_best_epochs=5,
    )

    # Space307 v43 has an explicit test split. Do not substitute validation data.
    metrics = model.evaluate(dataset_dir=str(dataset_dir), split="test")
    print("SPACE307_TEST_METRICS:", metrics)

    onnx_dir = output_dir / "onnx"
    model.export(format="onnx", output_dir=str(onnx_dir))
    print(f"SPACE307_EYE_TRAINED: {output_dir}")
    print(f"SPACE307_EYE_ONNX_EXPORTED: {onnx_dir}")


if __name__ == "__main__":
    main()
