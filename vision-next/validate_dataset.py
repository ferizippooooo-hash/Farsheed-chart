#!/usr/bin/env python3
"""Validate COCO candle masks with bounded per-image metadata and streamed annotations."""
from __future__ import annotations
import argparse, hashlib, json, math, sys
from pathlib import Path
import ijson
from PIL import Image

SPLITS = ("train", "valid", "test")
CATEGORY_NAME = "candlestick"

class DatasetError(ValueError):
    pass

def require(condition, message):
    if not condition:
        raise DatasetError(message)

def stream(path, prefix):
    with path.open("rb") as source:
        yield from ijson.items(source, prefix, use_float=True)

def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()

def validate_split(split_dir, split_name, global_names, global_hashes):
    path = split_dir / "_annotations.coco.json"
    require(path.is_file(), f"{split_name}: missing {path}")
    try:
        categories = list(stream(path, "categories.item"))
        require(len(categories) == 1 and categories[0].get("name") == CATEGORY_NAME,
                f"{split_name}: expected exactly one candlestick category")
        category_id = categories[0].get("id")
        require(isinstance(category_id, int) and not isinstance(category_id, bool),
                f"{split_name}: invalid category id")

        # Keep only dimensions and an annotation counter, not full COCO image dictionaries.
        image_info = {}
        image_count = 0
        for image in stream(path, "images.item"):
            image_count += 1
            image_id = image.get("id")
            name = image.get("file_name")
            require(isinstance(image_id, int) and not isinstance(image_id, bool),
                    f"{split_name}: invalid image id")
            require(image_id not in image_info, f"{split_name}: duplicate image id {image_id}")
            require(isinstance(name, str) and name and name not in global_names,
                    f"{split_name}: invalid, duplicate, or cross-split filename {name}")
            image_path = (split_dir / name).resolve()
            require(image_path.is_relative_to(split_dir.resolve()) and image_path.is_file(),
                    f"{split_name}: unsafe image path or missing image {name}")
            try:
                with Image.open(image_path) as image_file:
                    width, height = image_file.size
                    image_file.verify()
            except Exception as exc:
                raise DatasetError(f"{split_name}: unreadable image {name}: {exc}") from exc
            require(width > 0 and height > 0, f"{split_name}: invalid dimensions for {name}")
            require(image.get("width") == width and image.get("height") == height,
                    f"{split_name}: dimensions mismatch for {name}")
            digest = sha256(image_path)
            require(digest not in global_hashes, f"{split_name}: duplicate image content ({name})")
            global_names.add(name)
            global_hashes.add(digest)
            image_info[image_id] = [width, height, 0]
        require(image_count > 0, f"{split_name}: no images")

        annotation_count = 0
        last_annotation_id = None
        for annotation in stream(path, "annotations.item"):
            annotation_count += 1
            annotation_id = annotation.get("id")
            require(isinstance(annotation_id, int) and not isinstance(annotation_id, bool),
                    f"{split_name}: invalid annotation id")
            require(last_annotation_id is None or annotation_id > last_annotation_id,
                    f"{split_name}: annotation IDs are not strictly increasing")
            last_annotation_id = annotation_id

            image_id = annotation.get("image_id")
            require(isinstance(image_id, int) and not isinstance(image_id, bool),
                    f"{split_name}: invalid image reference at annotation {annotation_id}")
            info = image_info.get(image_id)
            require(info is not None, f"{split_name}: unknown image id {image_id}")
            require(annotation.get("category_id") == category_id,
                    f"{split_name}: wrong category id")
            width, height, _ = info
            bbox = annotation.get("bbox")
            require(
                isinstance(bbox, list) and len(bbox) == 4
                and all(isinstance(value, (int, float)) and not isinstance(value, bool)
                        and math.isfinite(value) for value in bbox),
                f"{split_name}: invalid bbox at annotation {annotation_id}",
            )
            x, y, box_width, box_height = bbox
            require(
                box_width > 0 and box_height > 0 and x >= 0 and y >= 0
                and x + box_width <= width and y + box_height <= height,
                f"{split_name}: bbox outside image at annotation {annotation_id}",
            )
            segmentation = annotation.get("segmentation")
            require(isinstance(segmentation, list) and bool(segmentation),
                    f"{split_name}: missing polygon segmentation at annotation {annotation_id}")
            for polygon in segmentation:
                require(isinstance(polygon, list) and len(polygon) >= 6 and len(polygon) % 2 == 0,
                        f"{split_name}: malformed polygon at annotation {annotation_id}")
                require(
                    all(isinstance(value, (int, float)) and not isinstance(value, bool)
                        and math.isfinite(value) for value in polygon),
                    f"{split_name}: invalid polygon coordinate at annotation {annotation_id}",
                )
                require(
                    all(0 <= polygon[index] <= (width if index % 2 == 0 else height)
                        for index in range(len(polygon))),
                    f"{split_name}: polygon outside image at annotation {annotation_id}",
                )
            info[2] += 1

        empty_images = sum(info[2] == 0 for info in image_info.values())
        return {
            "images": image_count,
            "candle_instances": annotation_count,
            "empty_annotation_images": empty_images,
        }
    except Exception as exc:
        if isinstance(exc, DatasetError):
            raise
        raise DatasetError(f"{split_name}: COCO read/validation failed: {exc}") from exc

def validate_dataset(root):
    require(root.is_dir(), f"dataset directory missing: {root}")
    global_names, global_hashes = set(), set()
    report = {}
    for split in SPLITS:
        result = validate_split(root / split, split, global_names, global_hashes)
        report[split] = result
        print(
            f"[{split}] validated {result['images']:,} images and "
            f"{result['candle_instances']:,} annotations",
            flush=True,
        )
    return report

def main():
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
