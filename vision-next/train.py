#!/usr/bin/env python3
"""Fine-tune RF-DETR-Seg-2XLarge on CHARTROO's validated COCO candle masks.

The current combined dataset is renderer-generated from real OHLC values. A
successful run is synthetic-domain pretraining only, not real-screenshot proof.
"""
from __future__ import annotations

import hashlib
import json
import os
import platform
import sys
from pathlib import Path
from typing import Any

from validate_dataset import validate_dataset


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def _positive_int(name: str, default: int, minimum: int = 1) -> int:
    raw = os.environ.get(name, str(default))
    try:
        value = int(raw)
    except ValueError as exc:
        raise SystemExit(f"CONFIG_ERROR: {name} must be an integer, got {raw!r}") from exc
    if value < minimum:
        raise SystemExit(f"CONFIG_ERROR: {name} must be >= {minimum}")
    return value


def main() -> None:
    # Heavy ML imports stay inside main so CPU CI can syntax-check this file
    # without installing the CUDA training stack.
    import torch
    import rfdetr
    # Choose the largest segmentation model that the free GPU can realistically host.
    # The default remains 2XLarge for owner-managed high-memory GPU runners.
    model_size = os.environ.get("CHARTROO_MODEL_SIZE", "2xlarge").strip().lower()
    model_classes = {
        "large": "RFDETRSegLarge",
        "xlarge": "RFDETRSegXLarge",
        "2xlarge": "RFDETRSeg2XLarge",
    }
    if model_size not in model_classes:
        raise SystemExit("CONFIG_ERROR: CHARTROO_MODEL_SIZE must be large, xlarge, or 2xlarge")
    model_class = getattr(rfdetr, model_classes[model_size], None)
    if model_class is None:
        raise SystemExit(f"MODEL_ERROR: installed rfdetr does not expose {model_classes[model_size]}")

    dataset_dir = Path(os.environ["CHARTROO_DATASET_DIR"]).expanduser().resolve()
    output_dir = Path(os.environ.get(
        "CHARTROO_OUTPUT_DIR", "artifacts/rfdetr-seg-2xlarge"
    )).expanduser().resolve()

    if not torch.cuda.is_available():
        raise SystemExit(
            "GPU_REQUIRED: RF-DETR-Seg-2XLarge fine-tuning requires a CUDA GPU. "
            "Do not substitute CPU-only CI."
        )

    manifest_path = dataset_dir / "dataset-manifest.json"
    if not manifest_path.is_file():
        raise SystemExit(f"DATASET_ERROR: missing {manifest_path}")
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    if manifest.get("synthetic_only") is not True:
        raise SystemExit(
            "DATASET_ERROR: expected the audited CHARTROO synthetic-only merged dataset; "
            "review provenance before training another dataset."
        )

    report = validate_dataset(dataset_dir)
    epochs = _positive_int("CHARTROO_EPOCHS", 30)
    batch_size = _positive_int("CHARTROO_BATCH_SIZE", 1)
    grad_accum_steps = _positive_int("CHARTROO_GRAD_ACCUM_STEPS", 16)
    workers = _positive_int("CHARTROO_NUM_WORKERS", 4, minimum=0)
    eval_batch_size = _positive_int("CHARTROO_EVAL_BATCH_SIZE", 1)
    resolution = _positive_int("CHARTROO_RESOLUTION", 768)
    learning_rate = float(os.environ.get("CHARTROO_LR", "0.0001"))
    if learning_rate <= 0:
        raise SystemExit("CONFIG_ERROR: CHARTROO_LR must be positive")

    device = torch.cuda.get_device_properties(0)
    output_dir.mkdir(parents=True, exist_ok=True)
    metadata: dict[str, Any] = {
        "project": "CHARTROO",
        "model": f"RF-DETR-Seg-{model_size}",
        "rfdetr_version": getattr(rfdetr, "__version__", "unknown"),
        "dataset_dir_name": dataset_dir.name,
        "dataset_manifest_sha256": _sha256(manifest_path),
        "dataset_manifest": manifest,
        "validated_splits": report,
        "dataset_scope": "synthetic rendered charts from real OHLC; not real screenshots",
        "training": {
            "epochs": epochs, "batch_size": batch_size,
            "grad_accum_steps": grad_accum_steps, "num_workers": workers,
            "eval_batch_size": eval_batch_size, "resolution": resolution,
            "lr": learning_rate, "gradient_checkpointing": True,
            "early_stopping": True, "early_stopping_patience": 8,
        },
        "runtime": {
            "python": sys.version, "platform": platform.platform(),
            "pytorch": torch.__version__, "cuda": torch.version.cuda,
            "gpu_name": device.name, "gpu_total_memory_bytes": device.total_memory,
        },
        "deployment_approval": False,
        "note": "Synthetic-domain training only. Real screenshot evaluation is a separate mandatory gate.",
    }
    (output_dir / "training-metadata.json").write_text(
        json.dumps(metadata, indent=2, default=str), encoding="utf-8"
    )
    print(json.dumps({
        "status": "TRAINING_PREFLIGHT_VALID",
        "gpu": device.name,
        "gpu_memory_gib": round(device.total_memory / (1024 ** 3), 2),
        "rfdetr_version": metadata["rfdetr_version"],
        "dataset_splits": report,
        "training": metadata["training"],
    }, indent=2, default=str), flush=True)

    # gradient_checkpointing is a model-constructor option, not train() config.
    # The model adapts its classification head to the one COCO category.
    model = model_class(gradient_checkpointing=True)
    model.train(
        dataset_dir=str(dataset_dir),
        output_dir=str(output_dir),
        epochs=epochs,
        batch_size=batch_size,
        grad_accum_steps=grad_accum_steps,
        num_workers=workers,
        eval_batch_size=eval_batch_size,
        resolution=resolution,
        lr=learning_rate,
        early_stopping=True,
        early_stopping_patience=8,
        early_stopping_min_delta=0.001,
        skip_best_epochs=1,
        checkpoint_interval=1,
        tensorboard=True,
    )

    checkpoints = sorted(
        str(path.relative_to(output_dir))
        for path in output_dir.rglob("*")
        if path.is_file() and path.suffix.lower() in {".pth", ".ckpt"}
    )
    if not checkpoints:
        raise SystemExit(
            "TRAINING_INCOMPLETE: training returned without a .pth or .ckpt checkpoint"
        )
    metadata["status"] = "TRAINING_FINISHED_CHECKPOINTS_FOUND"
    metadata["checkpoints"] = checkpoints
    (output_dir / "training-metadata.json").write_text(
        json.dumps(metadata, indent=2, default=str), encoding="utf-8"
    )
    print(json.dumps({
        "status": metadata["status"],
        "checkpoint_count": len(checkpoints),
        "checkpoints": checkpoints,
        "output_dir": str(output_dir),
        "deployment_approval": False,
    }, indent=2), flush=True)


if __name__ == "__main__":
    main()
