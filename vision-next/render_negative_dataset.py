#!/usr/bin/env python3
"""Generate diverse controlled hard negatives for candle instance segmentation.

All samples are synthetic. Pattern cards remain a separate chart-type-gate
negative family and must not be merged into candle segmentation training.
"""
from __future__ import annotations

import argparse
import json
import random
from pathlib import Path

from PIL import Image, ImageDraw

SIZE = (512, 384)
KINDS = ("pattern_cards", "dashboard_ui", "graphic_shapes", "non_candlestick_charts")
PALETTES = [
    ((12, 19, 34), (35, 49, 69), (35, 190, 170), (255, 125, 85), (225, 232, 240)),
    ((248, 250, 252), (218, 225, 233), (22, 145, 105), (220, 65, 75), (45, 55, 68)),
    ((24, 25, 31), (55, 57, 66), (65, 180, 235), (245, 155, 65), (235, 235, 240)),
    ((8, 24, 31), (28, 54, 60), (60, 205, 145), (245, 105, 95), (205, 220, 220)),
]


def _polyline(draw: ImageDraw.ImageDraw, points: list[tuple[int, int]], color, width=2):
    if len(points) >= 2:
        draw.line(points, fill=color, width=width, joint="curve")


def make_negative(kind: str, seed: int, path: Path) -> dict:
    rng = random.Random(seed)
    bg, panel, bull, bear, text = rng.choice(PALETTES)
    image = Image.new("RGB", SIZE, bg)
    draw = ImageDraw.Draw(image)

    if kind == "pattern_cards":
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
        template = rng.randrange(4)
        titles = ("MARKET OVERVIEW", "WATCHLIST / ORDER BOOK", "PORTFOLIO ANALYTICS", "ASSET SCREENER")
        draw.text((16, 10), titles[template], fill=text)
        if template == 0:
            # Dashboard rows with sparklines, values and status chips.
            for index in range(5):
                y = 43 + index * 65
                draw.rounded_rectangle((12, y, 500, y + 54), radius=6, fill=panel)
                draw.text((22, y + 8), f"ASSET {index + 1}", fill=text)
                pts = [(155 + j * 10, y + rng.randint(12, 42)) for j in range(16)]
                _polyline(draw, pts, rng.choice((bull, bear)), 2)
                draw.rounded_rectangle((345, y + 13, 480, y + 39), radius=5, outline=text, width=1)
        elif template == 1:
            for row in range(9):
                y = 48 + row * 35
                draw.line((18, y + 28, 494, y + 28), fill=panel, width=1)
                draw.text((24, y + 5), f"{100 + row * 7}.00", fill=text)
                draw.rectangle((180, y + 8, 180 + rng.randint(20, 230), y + 22), fill=rng.choice((bull, bear)))
                draw.text((430, y + 5), f"{rng.randint(1, 999)}", fill=text)
        elif template == 2:
            for index in range(8):
                x = 20 + index * 60
                h = rng.randint(25, 190)
                draw.rounded_rectangle((x, 330 - h, x + 38, 330), radius=3, fill=rng.choice((panel, bull, bear)))
                draw.text((x, 342), str(index + 1), fill=text)
            draw.text((20, 42), "VOLUME / PERFORMANCE", fill=text)
        else:
            for row in range(4):
                for col in range(5):
                    x, y = 18 + col * 96, 55 + row * 72
                    draw.rounded_rectangle((x, y, x + 84, y + 58), radius=5, fill=panel)
                    draw.text((x + 7, y + 7), f"{rng.randint(0, 99)}.{rng.randint(0, 99):02d}", fill=text)
                    draw.line((x + 8, y + 43, x + 74, y + rng.randint(22, 48)), fill=rng.choice((bull, bear)), width=2)

    elif kind == "graphic_shapes":
        draw.text((16, 10), "ABSTRACT GRAPHIC COMPOSITION", fill=text)
        for _ in range(65):
            x, y = rng.randint(4, 490), rng.randint(38, 365)
            color = rng.choice((panel, bull, bear, text))
            shape = rng.randrange(6)
            if shape == 0:
                draw.ellipse((x, y, x + rng.randint(5, 48), y + rng.randint(5, 48)), outline=color, width=rng.randint(1, 4))
            elif shape == 1:
                draw.rectangle((x, y, x + rng.randint(4, 58), y + rng.randint(4, 40)), fill=color)
            elif shape == 2:
                draw.line((x, y, x, y + rng.randint(3, 70)), fill=color, width=rng.randint(1, 4))
            elif shape == 3:
                _polyline(draw, [(x + j * 8, y + rng.randint(-22, 22)) for j in range(5)], color, 2)
            elif shape == 4:
                draw.arc((x, y, x + 45, y + 45), 0, rng.randint(90, 300), fill=color, width=3)
            else:
                draw.polygon([(x, y), (x + rng.randint(5, 35), y + rng.randint(5, 35)),
                              (x - rng.randint(2, 20), y + rng.randint(5, 35))], outline=color)

    elif kind == "non_candlestick_charts":
        # Financial-looking but non-candlestick plots: line, area, bars and
        # scatter. These are valid empty-mask examples for the candle segmenter.
        draw.text((16, 10), "ANALYTICS / STATISTICAL CHART", fill=text)
        left, top, right, bottom = 42, 48, 492, 336
        for i in range(1, 6):
            y = top + i * (bottom - top) // 6
            draw.line((left, y, right, y), fill=panel, width=1)
        template = rng.randrange(4)
        if template == 0:  # line plot
            pts = [(left + i * 18, rng.randint(top + 10, bottom - 10)) for i in range(25)]
            _polyline(draw, pts, bull, 3)
            for x, y in pts[::4]:
                draw.ellipse((x - 3, y - 3, x + 3, y + 3), fill=text)
        elif template == 1:  # ordinary vertical bars, no wicks
            for i in range(22):
                x = left + 5 + i * 20
                h = rng.randint(12, 180)
                draw.rectangle((x, bottom - h, x + rng.randint(5, 12), bottom), fill=rng.choice((bull, bear, panel)))
        elif template == 2:  # horizontal bars
            for i in range(10):
                y = top + 8 + i * 27
                draw.rectangle((left + 5, y, left + rng.randint(50, 400), y + 12), fill=rng.choice((bull, bear, panel)))
        else:  # scatter plot
            for _ in range(100):
                x, y = rng.randint(left, right), rng.randint(top, bottom)
                radius = rng.randint(2, 5)
                draw.ellipse((x - radius, y - radius, x + radius, y + radius), fill=rng.choice((bull, bear, text)))
    else:
        raise ValueError(f"unknown negative kind: {kind}")

    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, format="PNG")
    return {"id": seed, "file_name": path.name, "width": SIZE[0], "height": SIZE[1],
            "source": "synthetic_hard_negative", "negative_type": kind}


def build_negative_dataset(output: Path, per_kind_per_split: int = 10) -> dict:
    if per_kind_per_split < 1:
        raise ValueError("per-kind count must be positive")
    manifest = {"schema": "chartroo-negative-v2", "synthetic": True,
                "negative_only": True, "images_per_split": {}, "types": list(KINDS),
                "segmentation_safe_types": ["dashboard_ui", "graphic_shapes", "non_candlestick_charts"],
                "reserved_types": ["pattern_cards"]}
    for split_index, split in enumerate(("train", "valid", "test")):
        folder = output / split
        folder.mkdir(parents=True, exist_ok=True)
        images = []
        for kind_index, kind in enumerate(KINDS):
            for item in range(per_kind_per_split):
                image_id = split_index * 1000000 + kind_index * 10000 + item + 1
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
    print("NOTICE: all generated negatives are synthetic; real-photo negatives are still required.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
