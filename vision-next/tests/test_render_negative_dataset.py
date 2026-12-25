import tempfile
import unittest
from pathlib import Path

from PIL import Image, ImageChops

from render_negative_dataset import KINDS, SEGMENTATION_KINDS, make_negative, build_negative_dataset


class NegativeDatasetTests(unittest.TestCase):
    def test_all_negative_families_render_distinct_images(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            hashes = set()
            for index, kind in enumerate(KINDS):
                path = root / f"{kind}.png"
                item = make_negative(kind, 20261225 + index, path)
                self.assertEqual(item["negative_type"], kind)
                self.assertEqual(Image.open(path).size, (512, 384))
                hashes.add(path.read_bytes())
            self.assertEqual(len(hashes), len(KINDS))

    def test_manifest_marks_pattern_cards_as_reserved(self):
        with tempfile.TemporaryDirectory() as tmp:
            report = build_negative_dataset(Path(tmp), per_kind_per_split=2)
            self.assertIn("pattern_cards", report["reserved_types"])
            self.assertIn("non_candlestick_charts", report["segmentation_safe_types"])
            self.assertEqual(report["images_per_split"]["train"], len(SEGMENTATION_KINDS) * 2)


if __name__ == "__main__":
    unittest.main()
