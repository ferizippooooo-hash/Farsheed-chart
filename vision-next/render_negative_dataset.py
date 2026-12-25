#!/usr/bin/env python3
"""Generate controlled hard-negative images for candle segmentation.

All images are synthetic negatives: disconnected teaching cards, dashboard/UI
mockups and non-chart graphic compositions. They contain no continuous candle
chart and intentionally have empty COCO annotation lists.
"""
from __future__ import annotations

import argparse
import json
import random
from pathlib import Path

from PIL import Image, ImageDraw

SIZE = (512, 384)
KINDS = ("pattern_cards", "dashboard_ui", "graphic_shapes")


def make_negative(kind: str, seed: int, path: Path) -> dict:
    rng = random.Random(seed)
    palettes = [
        ((12, 19, 34), (35, 49, 69), (35, 190, 170), (255, 125, 85), (225, 232, 240)),
        ((248, 250, 252), (218, 225, 233), (22, 145, 105), (220, 65, 75), (45, 55, 68)),
        ((24, 25, 31), (55, 57, 66), (65, 180, 235), (245, 155, 65), (235, 235, 240)),
    ]
    bg, panel, bull, bear, text = rng.choice(palettes)
    image = Image.new("RGB", SIZE, bg)
    draw = ImageDraw.Draw(image)

    if kind == "pattern_cards":
        # Deliberately disconnected mini-pattern illustrations, not a time series.
        draw.text((18, 12), "CANDLE PATTERN STUDY", fill=text)
        labels = ("DOJI", "HAMMER", "ENGULFING", "STAR", "HARAMI", "SPINNING")
        for index, label in enumerate(labels):
            col, row = index % 3, index // 3
            x, y = 16 + col * 166, 52 + row * 158
            draw.rounded_rectangle((x, y, x + 150, y + 132), radius=8, fill=panel)
            draw.text((x + 8, y + 8), label, fill=text)
            center = x + rng.randint(55, 95)
            for offset in (-22, 0, 22):
                cy = y + rng.randint(58, 103)
                color = rng.choice((bull, bear))
                draw.line((center + offset, cy - 25, center + offset, cy + 25), fill=color, width=2)
                draw.rectangle((center + offset - 5, cy - 7, center + offset + 5, cy + 7), fill=color)
    elif kind == "dashboard_ui":
        draw.text((18, 12), "MARKET OVERVIEW  |  WATCHLIST", fill=text)
        for index in range(5):
            y = 48 + index * 64
            draw.rounded_rectangle((16, y, 496, y + 50), radius=7, fill=panel)
            draw.text((28, y + 9), f"ASSET {index + 1}", fill=text)
            draw.line((170, y + 25, 330, y + rng.randint(12, 38)), fill=rng.choice((bull, bear)), width=3)
            draw.rounded_rectangle((365, y + 12, 470, y + 37), radius=5, outline=text, width=1)
    else:
        draw.text((18, 12), "ABSTRACT GRAPHIC COMPOSITION", fill=text)
        for _ in range(28):
            x, y = rng.randint(8, 480), rng.randint(42, 350)
            color = rng.choice((panel, bull, bear, text))
            shape = rng.randrange(3)
            if shape == 0:
                draw.ellipse((x, y, x + rng.randint(8, 48), y + rng.randint(8, 48)), fill=color)
            elif shape == 1:
                draw.rectangle((x, y, x + rng.randint(8, 55), y + rng.randint(8, 38)), fill=color)
            else:
                draw.line((x, y, x + rng.randint(-40, 40), y + rng.randint(-30, 30)), fill=color, width=3)

    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, format="PNG")
    return {"id": seed, "file_name": path.name, "width": SIZE[0], "height": SIZE[1],
            "source": "synthetic_hard_negative", "negative_type": kind}


def build_negative_dataset(output: Path, per_kind_per_split: int = 10) -> dict:
    if per_kind_per_split < 1:
        raise ValueError("per-kind count must be positive")
    manifest = {"schema": "chartroo-negative-v1", "synthetic": True,
                "negative_only": True, "images_per_split": {}, "types": list(KINDS)}
    for split_index, split in enumerate(("train", "valid", "test")):
        folder = output / split
        folder.mkdir(parents=True, exist_ok=True)
        images = []
        for kind_index, kind in enumerate(KINDS):
            for item in range(per_kind_per_split):
                image_id = split_index * 100000 + kind_index * 1000 + item + 1
                name = f"{split}_{kind}_{item:04d}.png"
                images.append(make_negative(kind, image_id + 20261225, folder / name))
        coco = {"info": {"description": "CHARTROO synthetic hard-negative images",
                         "synthetic": True, "negative_only": True},
                "licenses": [], "images": images, "annotations": [],
                "categories": [{"id": 1, "name": "candlestick", "supercategory": "financial_chart"}]}
        (folder / "_annotations.coco.json").write_text(json.dumps(coco, indent=2), encoding="utf-8")
        manifest["images_per_split"][split] = len(images)
    output.mkdir(parents=True, exist_ok=True)
    (output / "dataset-manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    return manifest


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--per-kind-per-split", type=int, default=10)
    args = parser.parse_args()
    print(json.dumps(build_negative_dataset(args.output, args.per_kind_per_split), indent=2))
    print("NOTICE: these are synthetic hard negatives, not real-photo negatives.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
