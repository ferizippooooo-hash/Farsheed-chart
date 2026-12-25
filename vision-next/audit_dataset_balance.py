#!/usr/bin/env python3
"""O(1)-memory balance audit for the ordered COCO output of the CHARTROO merger."""
from __future__ import annotations
import argparse, json
from pathlib import Path
import ijson

SPLITS = ("train", "valid", "test")

def stream(path, prefix):
    with path.open("rb") as source:
        yield from ijson.items(source, prefix, use_float=True)

def audit_dataset(root, minimum_negative_fraction=0.08, maximum_negative_fraction=0.10):
    if not 0 <= minimum_negative_fraction < maximum_negative_fraction < 1:
        raise ValueError("negative fraction bounds must satisfy 0 <= min < max < 1")
    report = {
        "schema": "chartroo-dataset-balance-v4-ordered-stream",
        "target_negative_fraction": [minimum_negative_fraction, maximum_negative_fraction],
        "splits": {},
    }
    for split in SPLITS:
        path = root / split / "_annotations.coco.json"
        if not path.is_file():
            raise ValueError(f"missing annotation file: {path}")

        image_count = 0
        for image in stream(path, "images.item"):
            image_id = image.get("id")
            if not isinstance(image_id, int) or isinstance(image_id, bool):
                raise ValueError(f"{split}: invalid image id {image_id}")
            image_count += 1
            if image_id != image_count:
                raise ValueError(
                    f"{split}: merged image IDs must be sequential from 1; "
                    f"expected {image_count}, found {image_id}"
                )
        if image_count == 0:
            raise ValueError(f"{split}: no images")

        annotation_count = 0
        positive_images = 0
        last_image_id = 0
        for annotation in stream(path, "annotations.item"):
            image_id = annotation.get("image_id")
            if not isinstance(image_id, int) or isinstance(image_id, bool):
                raise ValueError(f"{split}: invalid annotation image id {image_id}")
            if image_id < last_image_id:
                raise ValueError(
                    f"{split}: annotations are not ordered by image id; "
                    "the constant-memory audit requires merger order"
                )
            if image_id < 1 or image_id > image_count:
                raise ValueError(f"{split}: annotation references unknown image {image_id}")
            if image_id > last_image_id:
                positive_images += 1
                last_image_id = image_id
            annotation_count += 1

        negative_images = image_count - positive_images
        fraction = negative_images / image_count
        report["splits"][split] = {
            "images": image_count,
            "positive_images": positive_images,
            "negative_images": negative_images,
            "negative_fraction": round(fraction, 6),
            "candle_instances": annotation_count,
            "mean_candles_per_positive_image": (
                round(annotation_count / positive_images, 3) if positive_images else 0.0
            ),
        }
        if positive_images == 0:
            raise ValueError(f"{split}: no positive candle images")
        if not minimum_negative_fraction <= fraction <= maximum_negative_fraction:
            raise ValueError(
                f"{split}: negative fraction {fraction:.3f} outside required range "
                f"[{minimum_negative_fraction:.3f},{maximum_negative_fraction:.3f}]"
            )
        print(
            f"[{split}] {image_count:,} images audited; "
            f"negatives={negative_images:,} ({fraction:.2%})",
            flush=True,
        )

    values = [report["splits"][split]["negative_fraction"] for split in SPLITS]
    report["max_split_fraction_spread"] = round(max(values) - min(values), 6)
    return report

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--dataset-dir", required=True, type=Path)
    parser.add_argument("--minimum-negative-fraction", type=float, default=0.08)
    parser.add_argument("--maximum-negative-fraction", type=float, default=0.10)
    args = parser.parse_args()
    result = audit_dataset(
        args.dataset_dir, args.minimum_negative_fraction, args.maximum_negative_fraction
    )
    print(json.dumps({"status": "BALANCE_VALID", **result}, indent=2))

if __name__ == "__main__":
    main()
