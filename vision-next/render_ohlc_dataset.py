#!/usr/bin/env python3
"""Stream OHLC windows to candle-segmentation images and COCO annotations."""
from __future__ import annotations
import argparse, csv, hashlib, json, math, os, shutil
from itertools import islice
from pathlib import Path
import random
from PIL import Image, ImageDraw

PALETTES = [
    {"bg": (12, 19, 34), "grid": (35, 49, 69), "bull": (35, 190, 170), "bear": (255, 125, 85), "axis": (145, 160, 180)},
    {"bg": (248, 250, 252), "grid": (224, 229, 235), "bull": (22, 145, 105), "bear": (220, 65, 75), "axis": (95, 105, 118)},
    {"bg": (18, 18, 22), "grid": (48, 48, 54), "bull": (0, 190, 120), "bear": (235, 65, 75), "axis": (160, 160, 170)},
    {"bg": (9, 25, 39), "grid": (30, 55, 73), "bull": (65, 180, 235), "bear": (245, 155, 65), "axis": (145, 165, 180)},
]

def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()

def iter_ohlc(path: Path):
    with path.open(newline="", encoding="utf-8-sig") as stream:
        reader = csv.DictReader(stream)
        if not reader.fieldnames:
            raise ValueError("CSV needs a header row")
        lookup = {name.strip().lower(): name for name in reader.fieldnames}
        required = ("open", "high", "low", "close")
        if any(key not in lookup for key in required):
            raise ValueError("CSV must contain Open, High, Low, Close columns")
        for line, row in enumerate(reader, start=2):
            try:
                values = {key: float(row[lookup[key]]) for key in required}
            except (TypeError, ValueError) as exc:
                raise ValueError(f"invalid OHLC value at CSV line {line}") from exc
            if not all(math.isfinite(value) for value in values.values()):
                raise ValueError(f"non-finite OHLC value at CSV line {line}")
            op, high, low, close = (values[key] for key in required)
            if low > min(op, close) or high < max(op, close) or low > high:
                raise ValueError(f"inconsistent OHLC bounds at CSV line {line}")
            yield values

def count_ohlc_rows(path: Path) -> int:
    count = sum(1 for _ in iter_ohlc(path))
    if count < 12:
        raise ValueError(f"at least 12 valid OHLC rows are required; found {count}")
    return count

def load_ohlc(path: Path) -> list[dict[str, float]]:
    """Compatibility helper for small tests; production rendering uses iter_ohlc."""
    rows = list(iter_ohlc(path))
    if len(rows) < 12:
        raise ValueError("at least 12 valid OHLC rows are required")
    return rows

def load_ohlc(path: Path) -> list[dict[str, float]]:
    """Compatibility helper for small tests; production rendering uses iter_ohlc."""
    rows = list(iter_ohlc(path))
    if len(rows) < 12:
        raise ValueError("at least 12 valid OHLC rows are required")
    return rows

def rect_polygon(x0: int, y0: int, x1: int, y1: int) -> list[float]:
    return [float(x0), float(y0), float(x1 + 1), float(y0),
            float(x1 + 1), float(y1 + 1), float(x0), float(y1 + 1)]

def render_window(rows: list[dict[str, float]], out_path: Path, image_id: int,
                  width: int = 768, height: int = 512, seed: int = 0) -> tuple[dict, list[dict]]:
    if len(rows) < 2:
        raise ValueError("a chart window needs at least two candles")
    rng = random.Random(seed)
    palette = PALETTES[rng.randrange(len(PALETTES))]
    left, top = rng.randint(18, 42), rng.randint(18, 34)
    right, bottom = width - rng.randint(42, 86), height - rng.randint(22, 42)
    plot_w, plot_h = right - left, bottom - top
    candle_width_ratio = rng.choice((0.34, 0.46, 0.58, 0.72, 0.84))
    grid_count = rng.randint(2, 7)
    draw_axis_labels = rng.choice((True, False))
    draw_vertical_grid = rng.choice((True, False))
    lows = [row["low"] for row in rows]
    highs = [row["high"] for row in rows]
    lo, hi = min(lows), max(highs)
    span = hi - lo
    if span <= 0:
        span = max(abs(hi) * 0.001, 1.0)
    pad = span * 0.06
    lo -= pad
    hi += pad

    def y_of(price: float) -> int:
        return max(top, min(bottom - 1, round(bottom - (price - lo) / (hi - lo) * plot_h)))

    image = Image.new("RGB", (width, height), palette["bg"])
    draw = ImageDraw.Draw(image)
    for index in range(1, grid_count + 1):
        y = top + round(index * plot_h / (grid_count + 1))
        draw.line((left, y, right, y), fill=palette["grid"], width=1)
    if draw_vertical_grid:
        for index in range(1, 5):
            x = left + round(index * plot_w / 5)
            draw.line((x, top, x, bottom), fill=palette["grid"], width=1)
    if draw_axis_labels:
        for index in range(1, 5):
            price = hi - (hi - lo) * index / 5
            draw.text((right + 4, top + round(index * plot_h / 5) - 5),
                      f"{price:.2f}", fill=palette["axis"])

    step = plot_w / len(rows)
    candle_w = max(1, min(12, int(step * candle_width_ratio)))
    annotations = []
    for index, row in enumerate(rows):
        cx = round(left + (index + 0.5) * step)
        yo, yh, yl, yc = map(y_of, (row["open"], row["high"], row["low"], row["close"]))
        color = palette["bull"] if row["close"] >= row["open"] else palette["bear"]
        body_top, body_bottom = min(yo, yc), max(yo, yc)
        if body_bottom == body_top:
            body_bottom = min(bottom, body_top + 1)
        x0 = max(left, cx - candle_w // 2)
        x1 = min(right - 1, cx + candle_w // 2)
        draw.line((cx, yh, cx, yl), fill=color, width=1)
        draw.rectangle((x0, body_top, x1, body_bottom), fill=color)
        polygons = []
        if yh < body_top:
            polygons.append(rect_polygon(cx, yh, cx, body_top - 1))
        if body_bottom < yl:
            polygons.append(rect_polygon(cx, body_bottom + 1, cx, yl))
        polygons.append(rect_polygon(x0, body_top, x1, body_bottom))
        annotations.append({
            "id": (image_id - 1) * len(rows) + index + 1,
            "image_id": image_id, "category_id": 1, "segmentation": polygons,
            "bbox": [float(x0), float(yh), float(x1 - x0 + 1), float(yl - yh + 1)],
            "area": float(sum((poly[2] - poly[0]) * (poly[5] - poly[1]) for poly in polygons)),
            "iscrowd": 0,
            "body_bbox_xywh": [x0, body_top, x1 - x0 + 1, body_bottom - body_top + 1],
            "wick_endpoints_xy": {"upper": [cx, yh], "lower": [cx, yl]},
            "direction": "bullish" if row["close"] >= row["open"] else "bearish",
            "source": "rendered_synthetic", "rendered_color_rgb": list(color),
        })
    image.save(out_path, format="PNG")
    return {
        "id": image_id, "file_name": out_path.name, "width": width, "height": height,
        "source": "rendered_synthetic",
        "render_style": {
            "style_seed": seed, "candle_width_ratio": candle_width_ratio,
            "grid_count": grid_count, "axis_labels": draw_axis_labels,
            "vertical_grid": draw_vertical_grid,
            "plot_margins": [left, top, width - right, height - bottom],
        },
    }, annotations

def _append_json(handle, value, first: bool) -> bool:
    if not first:
        handle.write(",")
    json.dump(value, handle, separators=(",", ":"), allow_nan=False)
    return False

def build_dataset(csv_path: Path, output: Path, window: int = 80, width: int = 768,
                  height: int = 512, stride: int | None = None) -> dict:
    if not csv_path.is_file():
        raise FileNotFoundError(csv_path)
    stride = window if stride is None else stride
    if window < 12 or stride < window:
        raise ValueError("window must be >=12 and stride must be >= window to prevent overlap across splits")

    row_count = count_ohlc_rows(csv_path)
    source_sha = sha256_file(csv_path)
    source_seed = int(source_sha[:8], 16)
    window_count = (row_count - window) // stride + 1
    if window_count < 3:
        raise ValueError("need at least three non-overlapping windows to populate train/valid/test")

    train_end = max(1, int(window_count * 0.70))
    valid_end = max(train_end + 1, int(window_count * 0.85))
    valid_end = min(valid_end, window_count - 1)
    ranges = {
        "train": (0, train_end),
        "valid": (train_end, valid_end),
        "test": (valid_end, window_count),
    }

    output.mkdir(parents=True, exist_ok=True)
    image_handles, annotation_handles = {}, {}
    image_first = {split: True for split in ranges}
    annotation_first = {split: True for split in ranges}
    counts = {split: {"images": 0, "candles": 0} for split in ranges}
    temp_paths = {}
    try:
        for split in ranges:
            folder = output / split
            folder.mkdir(parents=True, exist_ok=True)
            image_tmp = folder / "_images-array.partial"
            annotation_tmp = folder / "_annotations-array.partial"
            image_tmp.unlink(missing_ok=True)
            annotation_tmp.unlink(missing_ok=True)
            temp_paths[split] = (image_tmp, annotation_tmp)
            image_handles[split] = image_tmp.open("w", encoding="utf-8")
            annotation_handles[split] = annotation_tmp.open("w", encoding="utf-8")
            image_handles[split].write("[")
            annotation_handles[split].write("[")

        rows_iter = iter_ohlc(csv_path)
        for window_index in range(window_count):
            window_rows = list(islice(rows_iter, window))
            if len(window_rows) != window:
                raise RuntimeError("OHLC source changed or ended while rendering windows")
            split = next(name for name, (start, end) in ranges.items()
                         if start <= window_index < end)
            local_index = window_index - ranges[split][0] + 1
            folder = output / split
            filename = f"{split}_{local_index:05d}.png"
            info, annotations = render_window(
                window_rows, folder / filename, local_index, width, height,
                seed=source_seed ^ (window_index * stride + 271828),
            )
            info["source_row_start"] = window_index * stride
            info["source_row_end_exclusive"] = window_index * stride + window
            image_first[split] = _append_json(image_handles[split], info, image_first[split])
            for annotation in annotations:
                annotation_first[split] = _append_json(
                    annotation_handles[split], annotation, annotation_first[split]
                )
            counts[split]["images"] += 1
            counts[split]["candles"] += len(annotations)
            for _ in range(stride - window):
                next(rows_iter, None)

        for split in ranges:
            image_handles[split].write("]")
            annotation_handles[split].write("]")
            image_handles[split].close()
            annotation_handles[split].close()
            folder = output / split
            coco_tmp = folder / "_annotations.coco.json.partial"
            with coco_tmp.open("w", encoding="utf-8") as target:
                target.write('{"info":{"description":"CHARTROO merged candle segmentation dataset","synthetic":true},"licenses":[],"images":')
                with temp_paths[split][0].open("r", encoding="utf-8") as source:
                    shutil.copyfileobj(source, target, 1024 * 1024)
                target.write(',"annotations":')
                with temp_paths[split][1].open("r", encoding="utf-8") as source:
                    shutil.copyfileobj(source, target, 1024 * 1024)
                target.write(',"categories":[{"id":1,"name":"candlestick","supercategory":"financial_chart"}]}')
            coco_tmp.replace(folder / "_annotations.coco.json")
            for temp_path in temp_paths[split]:
                temp_path.unlink(missing_ok=True)

        manifest = {
            "schema": "chartroo-rendered-ohlc-v2-streaming",
            "source_csv": csv_path.name, "source_csv_sha256": source_sha,
            "source_rows": row_count, "synthetic": True,
            "window": window, "stride": stride,
            "renderer": "Pillow deterministic OHLC renderer",
            "style_seed_source": "SHA-256(source CSV) XOR window offset",
            "splits": counts,
        }
        manifest_tmp = output / "dataset-manifest.json.partial"
        manifest_tmp.write_text(json.dumps(manifest, indent=2), encoding="utf-8")
        manifest_tmp.replace(output / "dataset-manifest.json")
        return manifest
    finally:
        for handle in list(image_handles.values()) + list(annotation_handles.values()):
            if not handle.closed:
                handle.close()

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--csv", required=True, type=Path)
    parser.add_argument("--output", type=Path, default=Path("datasets/rendered-ohlc-pilot"))
    parser.add_argument("--window", type=int, default=80)
    parser.add_argument("--stride", type=int, default=None)
    parser.add_argument("--width", type=int, default=768)
    parser.add_argument("--height", type=int, default=512)
    args = parser.parse_args()
    report = build_dataset(args.csv, args.output, args.window, args.width, args.height, args.stride)
    print(json.dumps({"status": "RENDERED_SYNTHETIC_DATASET_CREATED", **report}, indent=2))
    print("NOTICE: rendered synthetic data is not real-chart validation.")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
