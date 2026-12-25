from __future__ import annotations

import random
import tempfile
import unittest
from pathlib import Path

from PIL import Image

from render_ohlc_dataset import render_window


def rasterize_axis_aligned_coco(polygons: list[list[float]], width: int, height: int) -> set[tuple[int, int]]:
    """Independent pixel-center rasterizer for the renderer's axis-aligned COCO rectangles."""
    pixels: set[tuple[int, int]] = set()
    for polygon in polygons:
        if len(polygon) != 8:
            raise AssertionError(f"expected a four-corner rectangle, got {len(polygon) // 2} vertices")
        xs = polygon[0::2]
        ys = polygon[1::2]
        x0, x1 = min(xs), max(xs)
        y0, y1 = min(ys), max(ys)
        for y in range(max(0, int(y0)), min(height, int(y1) + 1)):
            for x in range(max(0, int(x0)), min(width, int(x1) + 1)):
                if x + 0.5 >= x0 and x + 0.5 < x1 and y + 0.5 >= y0 and y + 0.5 < y1:
                    pixels.add((x, y))
    return pixels


def expected_pixels_from_geometry(annotation: dict) -> set[tuple[int, int]]:
    """Reconstruct body and wick pixels only from the exported geometry metadata."""
    bx, by, bw, bh = annotation["body_bbox_xywh"]
    upper_x, upper_y = annotation["wick_endpoints_xy"]["upper"]
    lower_x, lower_y = annotation["wick_endpoints_xy"]["lower"]
    result = {
        (x, y)
        for y in range(by, by + bh)
        for x in range(bx, bx + bw)
    }
    center_x = upper_x
    body_top, body_bottom = by, by + bh - 1
    for y in range(upper_y, body_top):
        result.add((center_x, y))
    for y in range(body_bottom + 1, lower_y + 1):
        result.add((center_x, y))
    return result


class RasterConsistencyTests(unittest.TestCase):
    def test_every_candle_polygon_matches_independent_body_wick_geometry(self):
        rng = random.Random(20261225)
        rows = []
        price = 100.0
        for index in range(80):
            op = price
            delta = rng.uniform(-1.8, 1.8)
            close = op + delta
            high = max(op, close) + rng.uniform(0.05, 1.2)
            low = min(op, close) - rng.uniform(0.05, 1.2)
            rows.append({"open": op, "high": high, "low": low, "close": close})
            price = close

        with tempfile.TemporaryDirectory() as tmp:
            image, annotations = render_window(rows, Path(tmp) / "raster-audit.png",
                                               image_id=1, width=768, height=512, seed=19)
            with Image.open(Path(tmp) / "raster-audit.png") as rendered_image:
                self.assertEqual(rendered_image.size, (768, 512))
                # Materialize immutable RGB pixel data while the file is open;
                # no Pillow Image/PixelAccess object escapes the context.
                pixel_data = list(rendered_image.convert("RGB").getdata())

            occupied: set[tuple[int, int]] = set()
            for annotation in annotations:
                actual = rasterize_axis_aligned_coco(annotation["segmentation"], 768, 512)
                expected = expected_pixels_from_geometry(annotation)
                self.assertEqual(actual, expected, f"mask mismatch for annotation {annotation['id']}")
                self.assertEqual(annotation["area"], float(len(expected)))
                expected_color = tuple(annotation["rendered_color_rgb"])
                self.assertTrue(all(pixel_data[y * 768 + x] == expected_color for x, y in actual))
                self.assertGreater(len(actual), 0)
                self.assertFalse(occupied.intersection(actual),
                                 f"candle masks overlap at annotation {annotation['id']}")
                occupied.update(actual)

    def test_renderer_masks_cover_all_exported_candle_instances(self):
        rows = [
            {"open": 100 + i * 0.1, "high": 101 + i * 0.1,
             "low": 99 + i * 0.1, "close": 100.6 + i * 0.1}
            for i in range(24)
        ]
        with tempfile.TemporaryDirectory() as tmp:
            _, annotations = render_window(rows, Path(tmp) / "coverage.png",
                                            image_id=3, width=640, height=360, seed=7)
        self.assertEqual(len(annotations), len(rows))
        self.assertEqual(len({item["id"] for item in annotations}), len(rows))
        for annotation in annotations:
            self.assertEqual(annotation["source"], "rendered_synthetic")
            self.assertEqual(len(expected_pixels_from_geometry(annotation)), annotation["area"])


if __name__ == "__main__":
    unittest.main()
