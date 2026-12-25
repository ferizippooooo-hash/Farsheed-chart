#!/usr/bin/env python3
"""Validate a multi-class COCO object-detection dataset (bounding boxes)."""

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
REQUIRED_CLASSES = {
    "bars", "candlestick", "haikenashi", "linear", "linePrice",
    "stop_loss_add_button", "take_profit_add_button",
}


class DetectionDatasetError(ValueError):
    pass


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise DetectionDatasetError(message)


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def validate_split(split_dir: Path, split_name: str) -> tuple[set[str], set[str], dict[str, int]]:
    annotation_path = split_dir / "_annotations.coco.json"
    _require(annotation_path.is_file(), f"{split_name}: missing {annotation_path}")
    try:
        data: dict[str, Any] = json.loads(annotation_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise DetectionDatasetError(f"{split_name}: invalid COCO JSON: {exc}") from exc

    categories = data.get("categories")
    images = data.get("images")
    annotations = data.get("annotations")
    _require(isinstance(categories, list) and bool(categories),
             f"{split_name}: categories must be non-empty")
    _require(isinstance(images, list) and bool(images),
             f"{split_name}: images must be non-empty")
    _require(isinstance(annotations, list), f"{split_name}: annotations must be a list")

    category_ids: set[int] = set()
    category_names: set[str] = set()
    category_name_by_id: dict[int, str] = {}
    for category in categories:
        cid, name = category.get("id"), category.get("name")
        _require(isinstance(cid, int) and not isinstance(cid, bool) and cid not in category_ids,
                 f"{split_name}: invalid/duplicate category id")
        _require(isinstance(name, str) and name and name not in category_names,
                 f"{split_name}: invalid/duplicate category name")
        category_ids.add(cid)
        category_names.add(name)
        category_name_by_id[cid] = name
    _require(REQUIRED_CLASSES.issubset(category_names),
             f"{split_name}: missing expected chart classes: {sorted(REQUIRED_CLASSES - category_names)}")

    image_by_id: dict[int, dict[str, Any]] = {}
    filenames: set[str] = set()
    file_hashes: set[str] = set()
    for image in images:
        image_id, filename = image.get("id"), image.get("file_name")
        _require(isinstance(image_id, int) and not isinstance(image_id, bool)
                 and image_id not in image_by_id,
                 f"{split_name}: invalid/duplicate image id")
        _require(isinstance(filename, str) and filename,
                 f"{split_name}: invalid image filename")
        _require(filename not in filenames, f"{split_name}: duplicate image filename {filename}")
        image_path = (split_dir / filename).resolve()
        _require(image_path.is_relative_to(split_dir.resolve()),
                 f"{split_name}: unsafe image path {filename}")
        _require(image_path.is_file(), f"{split_name}: missing image {filename}")
        try:
            with Image.open(image_path) as im:
                width, height = im.size
                im.verify()
        except Exception as exc:
            raise DetectionDatasetError(
                f"{split_name}: unreadable image {filename}: {exc}"
            ) from exc
        _require(image.get("width") == width and image.get("height") == height,
                 f"{split_name}: dimension mismatch for {filename}")
        digest = _sha256(image_path)
        _require(digest not in file_hashes,
                 f"{split_name}: duplicate image content detected ({filename})")
        file_hashes.add(digest)
        filenames.add(filename)
        image_by_id[image_id] = image

    annotation_ids: set[int] = set()
    class_counts = {name: 0 for name in sorted(category_names)}
    for ann in annotations:
        aid = ann.get("id")
        _require(isinstance(aid, int) and not isinstance(aid, bool) and aid not in annotation_ids,
                 f"{split_name}: invalid/duplicate annotation id")
        annotation_ids.add(aid)
        _require(ann.get("image_id") in image_by_id,
                 f"{split_name}: annotation references unknown image")
        category_id = ann.get("category_id")
        _require(category_id in category_ids,
                 f"{split_name}: annotation references unknown category")
        bbox = ann.get("bbox")
        _require(
            isinstance(bbox, list) and len(bbox) == 4
            and all(isinstance(v, (int, float)) and not isinstance(v, bool)
                    and math.isfinite(v) for v in bbox),
            f"{split_name}: annotation {aid} has invalid bbox",
        )
        x, y, width, height = bbox
        image = image_by_id[ann["image_id"]]
        _require(width > 0 and height > 0,
                 f"{split_name}: annotation {aid} has non-positive bbox")
        _require(x >= 0 and y >= 0
                 and x + width <= image["width"] + 1e-6
                 and y + height <= image["height"] + 1e-6,
                 f"{split_name}: annotation {aid} bbox outside image bounds")
        if "area" in ann:
            area = ann["area"]
            _require(isinstance(area, (int, float)) and not isinstance(area, bool)
                     and math.isfinite(area) and area > 0,
                     f"{split_name}: annotation {aid} has invalid area")
        if "iscrowd" in ann:
            _require(ann["iscrowd"] in (0, 1),
                     f"{split_name}: annotation {aid} has invalid iscrowd")
        class_counts[category_name_by_id[category_id]] += 1

    return filenames, file_hashes, {
        "images": len(images),
        "annotations": len(annotations),
        "classes": len(category_names),
        **{f"instances_{name}": count for name, count in class_counts.items()},
    }


def validate_dataset(root: Path) -> dict[str, dict[str, int]]:
    _require(root.is_dir(), f"dataset directory does not exist: {root}")
    seen_names: dict[str, str] = {}
    seen_hashes: dict[str, str] = {}
    report: dict[str, dict[str, int]] = {}
    for split in SPLITS:
        filenames, hashes, split_report = validate_split(root / split, split)
        for filename in filenames:
            _require(filename not in seen_names,
                     f"split leakage: {filename} appears in both {seen_names.get(filename)} and {split}")
            seen_names[filename] = split
        for digest in hashes:
            _require(digest not in seen_hashes,
                     f"split leakage: identical image content in {seen_hashes.get(digest)} and {split}")
            seen_hashes[digest] = split
        report[split] = split_report
    return report


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dataset-dir", required=True, type=Path)
    args = parser.parse_args()
    try:
        report = validate_dataset(args.dataset_dir)
    except DetectionDatasetError as exc:
        print(f"DETECTION_DATASET_INVALID: {exc}", file=sys.stderr)
        return 2
    print(json.dumps({"status": "DETECTION_DATASET_VALID", "splits": report}, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
