#!/usr/bin/env python3
"""Memory-bounded, resumable COCO merge for the CHARTROO candle pilot."""
from __future__ import annotations
import argparse, hashlib, json, os, random, shutil, tempfile
from pathlib import Path
import ijson

SPLITS = ("train", "valid", "test")
CATEGORY = {"id": 1, "name": "candlestick", "supercategory": "financial_chart"}

def items(path: Path, prefix: str):
    with path.open("rb") as stream:
        yield from ijson.items(stream, prefix, use_float=True)

def count_items(path: Path, prefix: str) -> int:
    return sum(1 for _ in items(path, prefix))

def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()

def sample_negative_images(path: Path, kinds: set[str], count: int, rng: random.Random):
    """Reservoir sample only the requested negative image metadata."""
    chosen = []
    seen = 0
    for item in items(path, "images.item"):
        if item.get("negative_type") not in kinds:
            continue
        seen += 1
        if len(chosen) < count:
            chosen.append(item)
        else:
            index = rng.randrange(seen)
            if index < count:
                chosen[index] = item
    if seen < count:
        raise ValueError(f"negative pool too small: need {count}, found {seen}")
    return sorted(chosen, key=lambda value: (value.get("negative_type", ""), value["file_name"])), seen

def evenly_spaced_indices(total: int, limit: int):
    """Deterministic chronological coverage without materializing all indices."""
    if total <= limit:
        return None
    if limit < 1:
        raise ValueError("image limit must be positive")
    if limit == 1:
        return {total // 2}
    return {
        (index * (total - 1) * 2 + (limit - 1)) // (2 * (limit - 1))
        for index in range(limit)
    }

def write_item(handle, item, first: bool) -> bool:
    if not first:
        handle.write(",")
    json.dump(item, handle, separators=(",", ":"), allow_nan=False)
    return False

def copy_verified(src: Path, dst: Path, seen_hashes: set[str]) -> str:
    """Copy atomically while hashing once; reuse verified files after interruptions."""
    dst.parent.mkdir(parents=True, exist_ok=True)

    # Interrupted runs may already have copied this exact output file.
    if dst.is_file() and dst.stat().st_size == src.stat().st_size:
        source_digest = sha256_file(src)
        if source_digest in seen_hashes:
            raise ValueError(f"duplicate image content within output split: {src}")
        if sha256_file(dst) == source_digest:
            seen_hashes.add(source_digest)
            return source_digest
    else:
        source_digest = None

    partial = dst.with_name(dst.name + ".partial")
    partial.unlink(missing_ok=True)
    digest = hashlib.sha256()
    try:
        with src.open("rb") as source, partial.open("wb") as target:
            for chunk in iter(lambda: source.read(1024 * 1024), b""):
                digest.update(chunk)
                target.write(chunk)
        copied_digest = digest.hexdigest()
        if source_digest is not None and copied_digest != source_digest:
            raise IOError(f"source changed while copying: {src}")
        source_digest = copied_digest
        if source_digest in seen_hashes:
            raise ValueError(f"duplicate image content within output split: {src}")
        os.replace(partial, dst)
        seen_hashes.add(source_digest)
        return source_digest
    finally:
        partial.unlink(missing_ok=True)

def source_fingerprint(positive_sources, negative_path, kinds, fraction, cap, seed):
    records = []
    for root, ann_path, image_count in positive_sources:
        stat = ann_path.stat()
        records.append((str(root), stat.st_size, stat.st_mtime_ns, image_count))
    neg_stat = negative_path.stat()
    payload = {
        "positive_sources": records,
        "negative_source": (str(negative_path), neg_stat.st_size, neg_stat.st_mtime_ns),
        "negative_kinds": sorted(kinds), "negative_fraction": fraction,
        "max_positive_images_per_source_per_split": cap, "seed": seed,
    }
    return hashlib.sha256(json.dumps(payload, sort_keys=True).encode("utf-8")).hexdigest()

def merge(positive_dirs, negative_dir, output, negative_kinds=None,
          negative_fraction=0.09, seed=20261226,
          max_positive_images_per_source_per_split=200):
    if not positive_dirs:
        raise ValueError("at least one positive dataset is required")
    if not 0 < negative_fraction < 1:
        raise ValueError("negative_fraction must be between 0 and 1")
    if max_positive_images_per_source_per_split < 1:
        raise ValueError("max_positive_images_per_source_per_split must be positive")
    kinds = negative_kinds or {"dashboard_ui", "graphic_shapes", "non_candlestick_charts"}
    output.mkdir(parents=True, exist_ok=True)
    manifest = {
        "schema": "chartroo-combined-coco-v4-streaming-capped",
        "synthetic_only": True,
        "negative_fraction_target": negative_fraction,
        "negative_sampling_seed": seed,
        "max_positive_images_per_source_per_split": max_positive_images_per_source_per_split,
        "positive_sampling": "deterministic evenly spaced chronological coverage per source and split",
        "sources": [], "splits": {},
    }

    for split_index, split in enumerate(SPLITS):
        print(f"[{split}] counting source images...", flush=True)
        positive_sources = []
        positive_count = 0
        for root in positive_dirs:
            ann_path = root / split / "_annotations.coco.json"
            if not ann_path.is_file():
                raise ValueError(f"missing {ann_path}")
            categories = list(items(ann_path, "categories.item"))
            if len(categories) != 1 or categories[0].get("name") != "candlestick":
                raise ValueError(f"{ann_path}: expected one candlestick category")
            source_count = count_items(ann_path, "images.item")
            if source_count < 1:
                raise ValueError(f"{ann_path}: no images")
            selected_count = min(source_count, max_positive_images_per_source_per_split)
            positive_count += selected_count
            positive_sources.append((root, ann_path, source_count))

        negative_path = negative_dir / split / "_annotations.coco.json"
        if not negative_path.is_file():
            raise ValueError(f"missing {negative_path}")
        neg_categories = list(items(negative_path, "categories.item"))
        if len(neg_categories) != 1 or neg_categories[0].get("name") != "candlestick":
            raise ValueError(f"{negative_path}: expected one candlestick category")

        fingerprint = source_fingerprint(
            positive_sources, negative_path, kinds, negative_fraction,
            max_positive_images_per_source_per_split, seed,
        )
        out = output / split
        out.mkdir(parents=True, exist_ok=True)
        coco_path = out / "_annotations.coco.json"
        marker_path = out / "merge-complete.json"
        if marker_path.is_file() and coco_path.is_file():
            try:
                marker = json.loads(marker_path.read_text(encoding="utf-8"))
                stat = coco_path.stat()
                if (marker.get("fingerprint") == fingerprint
                        and marker.get("coco_size") == stat.st_size
                        and marker.get("coco_mtime_ns") == stat.st_mtime_ns):
                    manifest["splits"][split] = marker["summary"]
                    print(f"[{split}] reusing completed split ({stat.st_size:,} bytes)", flush=True)
                    continue
            except (OSError, ValueError, KeyError, TypeError):
                pass

        required_negatives = round(positive_count * negative_fraction / (1 - negative_fraction))
        rng = random.Random(seed + split_index)
        selected_negatives, pool_count = sample_negative_images(
            negative_path, kinds, required_negatives, rng
        )
        print(
            f"[{split}] {positive_count:,} selected positive + {required_negatives:,} negative "
            f"images; max {max_positive_images_per_source_per_split} per source; streaming...",
            flush=True,
        )

        seen_names = set()
        seen_hashes = set()
        next_image_id = 1
        next_annotation_id = 1
        images_written = 0
        positive_written = 0
        annotation_count = 0
        with tempfile.TemporaryDirectory(prefix="chartroo-merge-") as temp_dir:
            temp_dir = Path(temp_dir)
            images_tmp = temp_dir / "images.json"
            annotations_tmp = temp_dir / "annotations.json"
            with images_tmp.open("w", encoding="utf-8") as image_out, annotations_tmp.open("w", encoding="utf-8") as ann_out:
                image_out.write("[")
                ann_out.write("[")
                image_first = True
                annotation_first = True

                for root, ann_path, source_count in positive_sources:
                    selected_indices = evenly_spaced_indices(
                        source_count, max_positive_images_per_source_per_split
                    )
                    source_split = (root / split).resolve()
                    id_map = {}
                    selected_index = 0
                    for ordinal, item in enumerate(items(ann_path, "images.item")):
                        if selected_indices is not None and ordinal not in selected_indices:
                            continue
                        old_id = item.get("id")
                        filename = item.get("file_name")
                        if not isinstance(old_id, int) or isinstance(old_id, bool):
                            raise ValueError(f"{ann_path}: invalid image id")
                        if not isinstance(filename, str) or not filename:
                            raise ValueError(f"{ann_path}: invalid image filename")
                        src = (root / split / filename).resolve()
                        if not src.is_relative_to(source_split) or not src.is_file():
                            raise ValueError(f"unsafe or missing image: {src}")
                        new_name = f"positive_{images_written + 1:07d}_{Path(filename).name}"
                        if new_name in seen_names:
                            raise ValueError(f"duplicate output filename: {new_name}")
                        seen_names.add(new_name)
                        copy_verified(src, out / new_name, seen_hashes)
                        new_item = dict(item)
                        new_item.update({
                            "id": next_image_id, "file_name": new_name,
                            "source_dataset_type": "positive",
                        })
                        image_first = write_item(image_out, new_item, image_first)
                        id_map[old_id] = next_image_id
                        next_image_id += 1
                        images_written += 1
                        positive_written += 1
                        selected_index += 1

                    for ann in items(ann_path, "annotations.item"):
                        new_image_id = id_map.get(ann.get("image_id"))
                        if new_image_id is None:
                            continue
                        new_ann = dict(ann)
                        new_ann.update({
                            "id": next_annotation_id,
                            "image_id": new_image_id,
                            "category_id": 1,
                        })
                        annotation_first = write_item(ann_out, new_ann, annotation_first)
                        next_annotation_id += 1
                        annotation_count += 1
                    print(
                        f"[{split}] source {root.name}: selected {selected_index:,}/{source_count:,}; "
                        f"images={images_written:,}, annotations={annotation_count:,}",
                        flush=True,
                    )

                for item in selected_negatives:
                    filename = item["file_name"]
                    src = (negative_dir / split / filename).resolve()
                    source_split = (negative_dir / split).resolve()
                    if not src.is_relative_to(source_split) or not src.is_file():
                        raise ValueError(f"unsafe or missing negative image: {src}")
                    new_name = f"negative_{images_written + 1:07d}_{Path(filename).name}"
                    if new_name in seen_names:
                        raise ValueError(f"duplicate output filename: {new_name}")
                    seen_names.add(new_name)
                    copy_verified(src, out / new_name, seen_hashes)
                    new_item = dict(item)
                    new_item.update({
                        "id": next_image_id, "file_name": new_name,
                        "source_dataset_type": "negative",
                    })
                    image_first = write_item(image_out, new_item, image_first)
                    next_image_id += 1
                    images_written += 1
                image_out.write("]")
                ann_out.write("]")

            coco_tmp = out / "_annotations.coco.json.partial"
            with coco_tmp.open("w", encoding="utf-8") as target:
                target.write('{"info":{"description":"CHARTROO merged candle segmentation dataset","synthetic":true},"licenses":[],"images":')
                with images_tmp.open("r", encoding="utf-8") as source:
                    shutil.copyfileobj(source, target, 1024 * 1024)
                target.write(',"annotations":')
                with annotations_tmp.open("r", encoding="utf-8") as source:
                    shutil.copyfileobj(source, target, 1024 * 1024)
                target.write(',"categories":')
                json.dump([CATEGORY], target, separators=(",", ":"))
                target.write("}")
            os.replace(coco_tmp, coco_path)

        negative_count = len(selected_negatives)
        summary = {
            "images": images_written,
            "positive_images": positive_written,
            "candle_instances": annotation_count,
            "negative_images": negative_count,
            "negative_pool_available": pool_count,
            "negative_fraction": negative_count / images_written if images_written else 0.0,
        }
        manifest["splits"][split] = summary
        coco_stat = coco_path.stat()
        marker = {
            "fingerprint": fingerprint, "coco_size": coco_stat.st_size,
            "coco_mtime_ns": coco_stat.st_mtime_ns, "summary": summary,
        }
        marker_tmp = marker_path.with_name(marker_path.name + ".partial")
        marker_tmp.write_text(json.dumps(marker, indent=2), encoding="utf-8")
        marker_tmp.replace(marker_path)
        print(
            f"[{split}] complete: {images_written:,} images, {annotation_count:,} annotations",
            flush=True,
        )

    manifest["sources"] = (
        [{"type": "positive", "path": str(path)} for path in positive_dirs]
        + [{"type": "negative", "path": str(negative_dir), "included_kinds": sorted(kinds)}]
    )
    manifest_tmp = output / "dataset-manifest.json.partial"
    manifest_tmp.write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    manifest_tmp.replace(output / "dataset-manifest.json")
    return manifest

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--positive-datasets", type=Path, nargs="+", required=True)
    parser.add_argument("--negative-dataset", type=Path, required=True)
    parser.add_argument("--negative-kinds", nargs="+",
                        default=["dashboard_ui", "graphic_shapes", "non_candlestick_charts"])
    parser.add_argument("--negative-fraction", type=float, default=0.09)
    parser.add_argument("--seed", type=int, default=20261226)
    parser.add_argument("--max-positive-images-per-source-per-split", type=int, default=200)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    result = merge(
        args.positive_datasets, args.negative_dataset, args.output,
        set(args.negative_kinds), args.negative_fraction, args.seed,
        args.max_positive_images_per_source_per_split,
    )
    print(json.dumps(result, indent=2))
if __name__ == "__main__":
    main()
