#!/usr/bin/env python3
"""Render OHLC windows into chart images with exact per-candle COCO polygons.

These outputs are controlled rendered/synthetic samples, never real-screenshot
validation. Each candle annotation contains separate body/wick rectangles and
pixel-coordinate geometry metadata.
"""
from __future__ import annotations

import argparse
import csv
import hashlib
import json
import math
import random
from pathlib import Path
from typing import Iterable

from PIL import Image, ImageDraw

PALETTES = [
    {"bg": (12, 19, 34), "grid": (35, 49, 69), "bull": (35, 190, 170), "bear": (255, 125, 85), "axis": (145, 160, 180)},
    {"bg": (248, 250, 252), "grid": (224, 229, 235), "bull": (22, 145, 105), "bear": (220, 65, 75), "axis": (95, 105, 118)},
    {"bg": (18, 18, 22), "grid": (48, 48, 54), "bull": (0, 190, 120), "bear": (235, 65, 75), "axis": (160, 160, 170)},
    {"bg": (9, 25, 39), "grid": (30, 55, 73), "bull": (65, 180, 235), "bear": (245, 155, 65), "axis": (145, 165, 180)},
]

def load_ohlc(path: Path) -> list[dict[str, float]]:
    with path.open(newline="", encoding="utf-8-sig") as f:
        reader = csv.DictReader(f)
        if not reader.fieldnames:
            raise ValueError("CSV needs a header row")
        lookup = {name.strip().lower(): name for name in reader.fieldnames}
        required = ("open", "high", "low", "close")
        if any(k not in lookup for k in required):
            raise ValueError("CSV must contain Open, High, Low, Close columns")
        rows = []
        for line, row in enumerate(reader, start=2):
            try:
                values = {k: float(row[lookup[k]]) for k in required}
            except (TypeError, ValueError) as exc:
                raise ValueError(f"invalid OHLC value at CSV line {line}") from exc
            if not all(math.isfinite(v) for v in values.values()):
                raise ValueError(f"non-finite OHLC value at CSV line {line}")
            o, h, l, c = (values[k] for k in required)
            if l > min(o, c) or h < max(o, c) or l > h:
                raise ValueError(f"inconsistent OHLC bounds at CSV line {line}")
            rows.append(values)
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
    left = rng.randint(18, 42)
    top = rng.randint(18, 34)
    right = width - rng.randint(42, 86)
    bottom = height - rng.randint(22, 42)
    plot_w, plot_h = right - left, bottom - top
    candle_width_ratio = rng.choice((0.34, 0.46, 0.58, 0.72, 0.84))
    grid_count = rng.randint(2, 7)
    draw_axis_labels = rng.choice((True, False))
    draw_vertical_grid = rng.choice((True, False))
    lows = [r["low"] for r in rows]
    highs = [r["high"] for r in rows]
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
    for i in range(1, grid_count + 1):
        y = top + round(i * plot_h / (grid_count + 1))
        draw.line((left, y, right, y), fill=palette["grid"], width=1)
    if draw_vertical_grid:
        for i in range(1, 5):
            x = left + round(i * plot_w / 5)
            draw.line((x, top, x, bottom), fill=palette["grid"], width=1)
    if draw_axis_labels:
        for i in range(1, 5):
            price = hi - (hi - lo) * i / 5
            draw.text((right + 4, top + round(i * plot_h / 5) - 5), f"{price:.2f}", fill=palette["axis"])
    n = len(rows)
    step = plot_w / n
    candle_w = max(1, min(12, int(step * candle_width_ratio)))
    annotations = []
    for idx, row in enumerate(rows):
        cx = round(left + (idx + 0.5) * step)
        yo, yh, yl, yc = map(y_of, (row["open"], row["high"], row["low"], row["close"]))
        color = palette["bull"] if row["close"] >= row["open"] else palette["bear"]
        body_top, body_bottom = min(yo, yc), max(yo, yc)
        if body_bottom == body_top:
            body_bottom = min(bottom, body_top + 1)
        x0, x1 = max(left, cx - candle_w // 2), min(right - 1, cx + candle_w // 2)
        wick_x0, wick_x1 = max(left, cx), min(right - 1, cx)
        # Draw wick first, then body. A one-pixel wick polygon is kept as a
        # separate component in COCO so the exact mask is a union of rectangles.
        draw.line((cx, yh, cx, yl), fill=color, width=1)
        draw.rectangle((x0, body_top, x1, body_bottom), fill=color)
        polygons = []
        # Upper wick excludes body pixels; lower wick excludes body pixels.
        if yh < body_top:
            polygons.append(rect_polygon(wick_x0, yh, wick_x1, body_top - 1))
        if body_bottom < yl:
            polygons.append(rect_polygon(wick_x0, body_bottom + 1, wick_x1, yl))
        polygons.append(rect_polygon(x0, body_top, x1, body_bottom))
        bx, by, bw, bh = x0, body_top, x1 - x0 + 1, body_bottom - body_top + 1
        bbox = [float(x0), float(yh), float(x1 - x0 + 1), float(yl - yh + 1)]
        annotations.append({
            "id": (image_id - 1) * len(rows) + idx + 1, "image_id": image_id, "category_id": 1,
            "segmentation": polygons, "bbox": bbox,
            "area": float(sum((p[2]-p[0])*(p[5]-p[1]) for p in polygons)),
            "iscrowd": 0,
            "body_bbox_xywh": [bx, by, bw, bh],
            "wick_endpoints_xy": {"upper": [cx, yh], "lower": [cx, yl]},
            "direction": "bullish" if row["close"] >= row["open"] else "bearish",
            "source": "rendered_synthetic",
            "rendered_color_rgb": list(color),
        })
    image.save(out_path, format="PNG")
    return {"id": image_id, "file_name": out_path.name, "width": width, "height": height,
            "source": "rendered_synthetic",
            "render_style": {"style_seed": seed, "candle_width_ratio": candle_width_ratio,
                             "grid_count": grid_count,
                             "axis_labels": draw_axis_labels,
                             "vertical_grid": draw_vertical_grid,
                             "plot_margins": [left, top, width - right, height - bottom]}}, annotations

def build_dataset(csv_path: Path, output: Path, window: int = 80, width: int = 768,
                  height: int = 512, stride: int | None = None) -> dict:
    rows = load_ohlc(csv_path)
    # Source-derived seeds prevent identical window indices across symbols/timeframes
    # from inheriting the same palette and layout sequence.
    source_seed = int(hashlib.sha256(csv_path.read_bytes()).hexdigest()[:8], 16)
    stride = window if stride is None else stride
    if window < 12 or stride < window:
        raise ValueError("window must be >=12 and stride must be >= window to prevent overlap across splits")
    starts = list(range(0, len(rows) - window + 1, stride))
    if len(starts) < 3:
        raise ValueError("need at least three non-overlapping windows to populate train/valid/test")
    # Chronological split with no overlapping windows: no adjacent-window leakage.
    n = len(starts)
    train_end = max(1, int(n * 0.70))
    valid_end = max(train_end + 1, int(n * 0.85))
    valid_end = min(valid_end, n - 1)
    split_starts = {"train": starts[:train_end], "valid": starts[train_end:valid_end],
                    "test": starts[valid_end:]}
    manifest = {"schema": "chartroo-rendered-ohlc-v1", "source_csv": csv_path.name,
                "source_csv_sha256": hashlib.sha256(csv_path.read_bytes()).hexdigest(),
                "synthetic": True, "window": window, "stride": stride,
                "renderer": "Pillow deterministic OHLC renderer",
                "style_seed_source": "SHA-256(source CSV) XOR window offset", "splits": {}}
    for split, selected in split_starts.items():
        folder = output / split
        folder.mkdir(parents=True, exist_ok=True)
        images, annotations = [], []
        for local_idx, start in enumerate(selected, start=1):
            image_id = local_idx
            filename = f"{split}_{local_idx:05d}.png"
            info, anns = render_window(rows[start:start+window], folder / filename,
                                        image_id, width, height, seed=source_seed ^ (start + 271828))
            info["source_row_start"] = start
            info["source_row_end_exclusive"] = start + window
            images.append(info)
            annotations.extend(anns)
        coco = {"info": {"description": "CHARTROO rendered OHLC synthetic candle masks",
                         "synthetic": True},
                "licenses": [], "images": images,
                "annotations": annotations,
                "categories": [{"id": 1, "name": "candlestick", "supercategory": "financial_chart"}]}
        (folder / "_annotations.coco.json").write_text(json.dumps(coco, indent=2), encoding="utf-8")
        manifest["splits"][split] = {"images": len(images), "candles": len(annotations)}
    output.mkdir(parents=True, exist_ok=True)
    (output / "dataset-manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    return manifest

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--csv", required=True, type=Path, help="OHLC CSV with Open/High/Low/Close columns")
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
