#!/usr/bin/env python3
"""Strict validator for CHARTROO's RF-DETR-Seg COCO dataset."""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import sys
from pathlib import Path
from typing import Any

from PIL import Image

SPLITS = ("train", "valid", "test")
CATEGORY_NAME = "candlestick"


class DatasetError(ValueError):
    pass


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise DatasetError(message)


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def validate_split(split_dir: Path, split_name: str) -> tuple[set[str], set[str], int, int]:
    annotation_path = split_dir / "_annotations.coco.json"
    _require(annotation_path.is_file(), f"{split_name}: missing {annotation_path}")

    try:
        data: dict[str, Any] = json.loads(annotation_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise DatasetError(f"{split_name}: cannot read COCO JSON: {exc}") from exc

    categories = data.get("categories")
    _require(isinstance(categories, list), f"{split_name}: categories must be a list")
    _require(
        len(categories) == 1 and categories[0].get("name") == CATEGORY_NAME,
        f"{split_name}: expected exactly one category named '{CATEGORY_NAME}'",
    )
    category_id = categories[0].get("id")
    _require(isinstance(category_id, int) and not isinstance(category_id, bool),
             f"{split_name}: category id must be an integer")

    images = data.get("images")
    annotations = data.get("annotations")
    _require(isinstance(images, list), f"{split_name}: images must be a list")
    _require(isinstance(annotations, list), f"{split_name}: annotations must be a list")
    _require(bool(images), f"{split_name}: no images found")

    image_by_id: dict[int, dict[str, Any]] = {}
    filenames: set[str] = set()
    content_hashes: set[str] = set()
    for image in images:
        image_id = image.get("id")
        filename = image.get("file_name")
        _require(isinstance(image_id, int) and not isinstance(image_id, bool),
                 f"{split_name}: invalid image id")
        _require(image_id not in image_by_id, f"{split_name}: duplicate image id {image_id}")
        _require(isinstance(filename, str) and filename, f"{split_name}: invalid file_name")
        _require(filename not in filenames, f"{split_name}: duplicate filename {filename}")
        image_path = (split_dir / filename).resolve()
        _require(image_path.is_relative_to(split_dir.resolve()),
                 f"{split_name}: unsafe image path {filename}")
        _require(image_path.is_file(), f"{split_name}: image missing: {image_path}")
        try:
            with Image.open(image_path) as im:
                width, height = im.size
                im.verify()
        except Exception as exc:
            raise DatasetError(f"{split_name}: unreadable image {filename}: {exc}") from exc
        _require(image.get("width") == width, f"{split_name}: width mismatch for {filename}")
        _require(image.get("height") == height, f"{split_name}: height mismatch for {filename}")
        digest = _sha256(image_path)
        _require(digest not in content_hashes,
                 f"{split_name}: duplicate image content detected ({filename})")
        content_hashes.add(digest)
        image_by_id[image_id] = image
        filenames.add(filename)

    annotation_ids: set[int] = set()
    per_image_counts = {image_id: 0 for image_id in image_by_id}
    for ann in annotations:
        ann_id = ann.get("id")
        _require(isinstance(ann_id, int) and not isinstance(ann_id, bool),
                 f"{split_name}: annotation id must be integer")
        _require(ann_id not in annotation_ids, f"{split_name}: duplicate annotation id {ann_id}")
        annotation_ids.add(ann_id)

        image_id = ann.get("image_id")
        _require(image_id in image_by_id,
                 f"{split_name}: annotation references unknown image {image_id}")
        _require(ann.get("category_id") == category_id, f"{split_name}: wrong category id")
        bbox = ann.get("bbox")
        _require(
            isinstance(bbox, list) and len(bbox) == 4
            and all(isinstance(v, (int, float)) and not isinstance(v, bool)
                    and math.isfinite(v) for v in bbox),
            f"{split_name}: annotation {ann_id} has invalid bbox",
        )
        x, y, w, h = bbox
        image = image_by_id[image_id]
        _require(w > 0 and h > 0, f"{split_name}: annotation {ann_id} has non-positive bbox")
        _require(
            x >= 0 and y >= 0 and x + w <= image["width"] and y + h <= image["height"],
            f"{split_name}: annotation {ann_id} bbox is outside image bounds",
        )

        segmentation = ann.get("segmentation")
        _require(
            isinstance(segmentation, list) and bool(segmentation),
            f"{split_name}: annotation {ann_id} must have polygon segmentation",
        )
        for polygon in segmentation:
            _require(
                isinstance(polygon, list) and len(polygon) >= 6 and len(polygon) % 2 == 0,
                f"{split_name}: annotation {ann_id} has malformed polygon",
            )
            _require(
                all(isinstance(v, (int, float)) and not isinstance(v, bool)
                    and math.isfinite(v) for v in polygon),
                f"{split_name}: annotation {ann_id} polygon contains invalid coordinates",
            )
            _require(
                all(0 <= polygon[i] <= image["width"] if i % 2 == 0
                    else 0 <= polygon[i] <= image["height"]
                    for i in range(len(polygon))),
                f"{split_name}: annotation {ann_id} polygon is outside image bounds",
            )
        per_image_counts[image_id] += 1

    negative_images = sum(count == 0 for count in per_image_counts.values())
    return filenames, content_hashes, len(annotations), negative_images


def validate_dataset(dataset_dir: Path) -> dict[str, dict[str, int]]:
    _require(dataset_dir.is_dir(), f"dataset directory does not exist: {dataset_dir}")
    seen_names: dict[str, str] = {}
    seen_hashes: dict[str, str] = {}
    report: dict[str, dict[str, int]] = {}

    for split in SPLITS:
        filenames, hashes, instance_count, negative_count = validate_split(
            dataset_dir / split, split
        )
        for filename in filenames:
            _require(filename not in seen_names,
                     f"split leakage: {filename} appears in both {seen_names.get(filename)} and {split}")
            seen_names[filename] = split
        for digest in hashes:
            _require(digest not in seen_hashes,
                     f"split leakage: identical image content in {seen_hashes.get(digest)} and {split}")
            seen_hashes[digest] = split
        report[split] = {
            "images": len(filenames),
            "candle_instances": instance_count,
            "empty_annotation_images": negative_count,
        }
    return report


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dataset-dir", required=True, type=Path)
    args = parser.parse_args()
    try:
        report = validate_dataset(args.dataset_dir)
    except DatasetError as exc:
        print(f"DATASET_INVALID: {exc}", file=sys.stderr)
        return 2
    print(json.dumps({"status": "DATASET_VALID", "splits": report}, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
