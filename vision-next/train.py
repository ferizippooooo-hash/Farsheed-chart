#!/usr/bin/env python3
"""Fine-tune RF-DETR-Seg-2XLarge on a verified COCO candle-mask dataset."""

from __future__ import annotations

import os
from pathlib import Path

import torch
from rfdetr import RFDETRSeg2XLarge

from validate_dataset import validate_dataset


def main() -> None:
    dataset_dir = Path(os.environ["CHARTROO_DATASET_DIR"]).expanduser().resolve()
    output_dir = Path(
        os.environ.get("CHARTROO_OUTPUT_DIR", "artifacts/rfdetr-seg-2xlarge")
    ).expanduser().resolve()

    if not torch.cuda.is_available():
        raise SystemExit(
            "GPU_REQUIRED: RF-DETR-Seg-2XLarge fine-tuning must run on a CUDA GPU; "
            "CPU-only CI is reserved for validation and inference smoke tests."
        )

    report = validate_dataset(dataset_dir)
    print("Validated dataset:", report)

    epochs = int(os.environ.get("CHARTROO_EPOCHS", "100"))
    batch_size = int(os.environ.get("CHARTROO_BATCH_SIZE", "1"))
    grad_accum_steps = int(os.environ.get("CHARTROO_GRAD_ACCUM_STEPS", "16"))
    workers = int(os.environ.get("CHARTROO_NUM_WORKERS", "4"))

    # gradient_checkpointing is a model-constructor option in RF-DETR 1.14.0,
    # not a train() keyword. The notes keyword is supported by train().
    model = RFDETRSeg2XLarge(gradient_checkpointing=True)
    model.train(
        dataset_dir=str(dataset_dir),
        output_dir=str(output_dir),
        epochs=epochs,
        batch_size=batch_size,
        grad_accum_steps=grad_accum_steps,
        num_workers=workers,
        resolution=768,
        lr=5e-5,
        early_stopping=True,
        notes={
            "project": "CHARTROO",
            "model": "RF-DETR-Seg-2XLarge",
            "dataset_validation": report,
            "purpose": "financial candlestick instance segmentation",
        },
    )
    print(f"TRAINING_COMPLETE: checkpoints and logs saved to {output_dir}")


if __name__ == "__main__":
    main()
