from __future__ import annotations

import json
import tempfile
import unittest
from pathlib import Path

from PIL import Image

from validate_dataset import DatasetError, validate_dataset


class DatasetValidatorTests(unittest.TestCase):
    def _make_split(self, root: Path, split: str, filename: str, annotations: list,
                    color: tuple[int, int, int] | None = None) -> None:
        folder = root / split
        folder.mkdir(parents=True)
        fill = color or {"train": (10, 20, 30), "valid": (40, 50, 60), "test": (70, 80, 90)}[split]
        Image.new("RGB", (100, 80), fill).save(folder / filename)
        payload = {
            "images": [{"id": 1, "file_name": filename, "width": 100, "height": 80}],
            "annotations": annotations,
            "categories": [{"id": 1, "name": "candlestick"}],
        }
        (folder / "_annotations.coco.json").write_text(json.dumps(payload), encoding="utf-8")

    def _make_all_splits(self, root: Path, train_name: str = "train.png",
                         valid_name: str = "valid.png", test_name: str = "test.png") -> None:
        for split, filename in (("train", train_name), ("valid", valid_name), ("test", test_name)):
            self._make_split(root, split, filename, [])

    def test_accepts_valid_polygon_masks_and_empty_negative_images(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            ann = [{
                "id": 1, "image_id": 1, "category_id": 1,
                "bbox": [10, 10, 20, 40], "area": 300,
                "iscrowd": 0, "segmentation": [[10, 10, 30, 10, 30, 50, 10, 50]],
            }]
            self._make_split(root, "train", "train.png", ann)
            self._make_split(root, "valid", "valid.png", [])
            self._make_split(root, "test", "test.png", [])
            report = validate_dataset(root)
            self.assertEqual(report["train"]["candle_instances"], 1)
            self.assertEqual(report["valid"]["empty_annotation_images"], 1)

    def test_rejects_split_leakage(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            self._make_split(root, "train", "same.png", [])
            self._make_split(root, "valid", "same.png", [])
            self._make_split(root, "test", "test.png", [])
            with self.assertRaisesRegex(DatasetError, "split leakage"):
                validate_dataset(root)

    def test_rejects_identical_image_content_under_different_names(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            shared = (12, 34, 56)
            self._make_split(root, "train", "train.png", [], shared)
            self._make_split(root, "valid", "renamed.png", [], shared)
            self._make_split(root, "test", "test.png", [], (70, 80, 90))
            with self.assertRaisesRegex(DatasetError, "identical image content"):
                validate_dataset(root)

    def test_rejects_image_path_traversal(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            self._make_all_splits(root)
            path = root / "train" / "_annotations.coco.json"
            payload = json.loads(path.read_text(encoding="utf-8"))
            payload["images"][0]["file_name"] = "../outside.png"
            path.write_text(json.dumps(payload), encoding="utf-8")
            with self.assertRaisesRegex(DatasetError, "unsafe image path"):
                validate_dataset(root)

    def test_rejects_missing_polygon(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            ann = [{
                "id": 1, "image_id": 1, "category_id": 1,
                "bbox": [10, 10, 20, 40], "segmentation": [],
            }]
            self._make_split(root, "train", "train.png", ann)
            self._make_split(root, "valid", "valid.png", [])
            self._make_split(root, "test", "test.png", [])
            with self.assertRaisesRegex(DatasetError, "polygon segmentation"):
                validate_dataset(root)


if __name__ == "__main__":
    unittest.main()
