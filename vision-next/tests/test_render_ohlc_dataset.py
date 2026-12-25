from __future__ import annotations

import csv
import json
import tempfile
import unittest
from pathlib import Path

from render_ohlc_dataset import build_dataset, load_ohlc
from validate_dataset import validate_dataset


class RenderOhlcDatasetTests(unittest.TestCase):
    def make_csv(self, path: Path, count: int = 48) -> None:
        with path.open("w", newline="", encoding="utf-8") as f:
            writer = csv.DictWriter(f, fieldnames=["Open", "High", "Low", "Close"])
            writer.writeheader()
            price = 100.0
            for i in range(count):
                op = price
                delta = (0.7 + (i % 5) * 0.13) if i % 2 == 0 else (-0.45 - (i % 7) * 0.09)
                close = price + delta
                writer.writerow({"Open": op, "High": max(op, close) + 0.55 + (i % 4) * 0.07,
                                 "Low": min(op, close) - 0.42 - (i % 6) * 0.05, "Close": close})
                price = close

    def test_builds_coco_masks_and_geometry_metadata(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            csv_path = root / "ohlc.csv"
            self.make_csv(csv_path)
            out = root / "dataset"
            manifest = build_dataset(csv_path, out, window=12, stride=12, width=320, height=240)
            self.assertTrue(manifest["synthetic"])
            report = validate_dataset(out)
            self.assertEqual(set(report), {"train", "valid", "test"})
            coco = json.loads((out / "train" / "_annotations.coco.json").read_text())
            ann = coco["annotations"][0]
            self.assertGreaterEqual(len(ann["segmentation"]), 1)
            self.assertEqual(len(ann["body_bbox_xywh"]), 4)
            self.assertEqual(set(ann["wick_endpoints_xy"]), {"upper", "lower"})
            self.assertEqual(ann["source"], "rendered_synthetic")
            styles = [item["render_style"] for item in coco["images"]]
            self.assertGreater(len({json.dumps(style, sort_keys=True) for style in styles}), 1)
            width, height = coco["images"][0]["width"], coco["images"][0]["height"]
            self.assertTrue(all(0 <= point <= max(width, height)
                                for polygon in ann["segmentation"] for point in polygon))
            self.assertGreater(ann["area"], 0)
            self.assertEqual(len(ann["body_bbox_xywh"]), 4)

    def test_requires_all_three_nonempty_splits(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            csv_path = root / "ohlc.csv"
            self.make_csv(csv_path, count=36)
            with self.assertRaisesRegex(ValueError, "at least four non-overlapping windows"):
                build_dataset(csv_path, root / "dataset", window=12, stride=12)

    def test_rejects_overlapping_split_windows(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            csv_path = root / "ohlc.csv"
            self.make_csv(csv_path)
            with self.assertRaises(ValueError):
                build_dataset(csv_path, root / "dataset", window=12, stride=6)

    def test_rejects_inconsistent_ohlc(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "bad.csv"
            path.write_text("Open,High,Low,Close\n10,9,8,11\n" * 12)
            with self.assertRaises(ValueError):
                load_ohlc(path)


if __name__ == "__main__":
    unittest.main()
