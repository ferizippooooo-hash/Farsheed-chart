#!/usr/bin/env python3
"""Audit image-level positive/negative balance in a COCO candle dataset."""
from __future__ import annotations

import argparse
import json
from pathlib import Path

SPLITS = ("train", "valid", "test")


def audit_dataset(dataset_dir: Path, minimum_negative_fraction: float = 0.10) -> dict:
    if not 0 <= minimum_negative_fraction < 1:
        raise ValueError("minimum negative fraction must be in [0, 1)")
    report = {"schema": "chartroo-dataset-balance-v1", "splits": {}}
    for split in SPLITS:
        annotation_path = dataset_dir / split / "_annotations.coco.json"
        if not annotation_path.is_file():
            raise ValueError(f"missing annotation file: {annotation_path}")
        data = json.loads(annotation_path.read_text(encoding="utf-8"))
        images = data.get("images", [])
        annotations = data.get("annotations", [])
        image_ids = {image["id"] for image in images}
        counts = {image_id: 0 for image_id in image_ids}
        for annotation in annotations:
            image_id = annotation.get("image_id")
            if image_id not in counts:
                raise ValueError(f"{split}: annotation references unknown image {image_id}")
            counts[image_id] += 1
        negative = sum(count == 0 for count in counts.values())
        positive = len(images) - negative
        fraction = negative / len(images) if images else 0.0
        report["splits"][split] = {
            "images": len(images),
            "positive_images": positive,
            "negative_images": negative,
            "negative_fraction": round(fraction, 6),
            "candle_instances": len(annotations),
            "mean_candles_per_positive_image": round(len(annotations) / positive, 3) if positive else 0.0,
        }
        if not images:
            raise ValueError(f"{split}: no images")
        if positive == 0:
            raise ValueError(f"{split}: no positive candle images")
        if fraction < minimum_negative_fraction:
            raise ValueError(
                f"{split}: negative fraction {fraction:.3f} is below required "
                f"{minimum_negative_fraction:.3f}"
            )
    return report


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dataset-dir", required=True, type=Path)
    parser.add_argument("--minimum-negative-fraction", type=float, default=0.10)
    args = parser.parse_args()
    report = audit_dataset(args.dataset_dir, args.minimum_negative_fraction)
    print(json.dumps({"status": "BALANCE_VALID", **report}, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
