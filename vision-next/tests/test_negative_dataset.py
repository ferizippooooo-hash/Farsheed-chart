from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

from render_negative_dataset import build_negative_dataset
from validate_dataset import validate_dataset


class NegativeDatasetTests(unittest.TestCase):
    def test_builds_empty_annotation_hard_negatives_for_all_splits(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "negative"
            manifest = build_negative_dataset(root, per_kind_per_split=2)
            report = validate_dataset(root)
            self.assertTrue(manifest["negative_only"])
            self.assertEqual(set(manifest["types"]),
                             {"pattern_cards", "dashboard_ui", "graphic_shapes", "non_candlestick_charts"})
            for split in ("train", "valid", "test"):
                self.assertEqual(report[split]["images"], 8)
                self.assertEqual(report[split]["candle_instances"], 0)
                self.assertEqual(report[split]["empty_annotation_images"], 8)


if __name__ == "__main__":
    unittest.main()
