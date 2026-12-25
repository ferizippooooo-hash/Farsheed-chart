import json
import tempfile
import unittest
from pathlib import Path

from PIL import Image

from validate_detection_dataset import DetectionDatasetError, validate_dataset


CLASSES = [
    "bars", "candlestick", "haikenashi", "linear", "linePrice",
    "stop_loss_add_button", "take_profit_add_button",
]


def make_split(root: Path, split: str, image_name: str, image_id: int,
               pixel: tuple[int, int, int] | None = None) -> None:
    directory = root / split
    directory.mkdir(parents=True, exist_ok=True)
    color = pixel if pixel is not None else (image_id * 20, 30, 40)
    Image.new("RGB", (100, 80), color).save(directory / image_name)
    categories = [{"id": i + 1, "name": name} for i, name in enumerate(CLASSES)]
    annotations = [{
        "id": 1, "image_id": image_id, "category_id": 2,
        "bbox": [10, 10, 20, 30], "area": 600, "iscrowd": 0,
    }]
    data = {
        "images": [{"id": image_id, "file_name": image_name, "width": 100, "height": 80}],
        "categories": categories,
        "annotations": annotations,
    }
    (directory / "_annotations.coco.json").write_text(json.dumps(data), encoding="utf-8")


class DetectionDatasetValidatorTests(unittest.TestCase):
    def _make_dataset(self, root: Path) -> None:
        make_split(root, "train", "train.png", 1)
        make_split(root, "valid", "valid.png", 2)
        make_split(root, "test", "test.png", 3)

    def test_accepts_valid_multiclass_coco_detection_dataset(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            self._make_dataset(root)
            report = validate_dataset(root)
            self.assertEqual(report["train"]["annotations"], 1)
            self.assertEqual(report["valid"]["classes"], 7)
            self.assertEqual(report["test"]["images"], 1)

    def test_rejects_out_of_bounds_boxes(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            self._make_dataset(root)
            path = root / "train" / "_annotations.coco.json"
            data = json.loads(path.read_text(encoding="utf-8"))
            data["annotations"][0]["bbox"] = [90, 10, 20, 30]
            path.write_text(json.dumps(data), encoding="utf-8")
            with self.assertRaisesRegex(DetectionDatasetError, "outside image bounds"):
                validate_dataset(root)

    def test_rejects_non_finite_box_coordinates(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            self._make_dataset(root)
            path = root / "train" / "_annotations.coco.json"
            data = json.loads(path.read_text(encoding="utf-8"))
            data["annotations"][0]["bbox"] = [float("nan"), 10, 20, 30]
            path.write_text(json.dumps(data), encoding="utf-8")
            with self.assertRaisesRegex(DetectionDatasetError, "invalid bbox"):
                validate_dataset(root)

    def test_rejects_missing_expected_class(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            self._make_dataset(root)
            path = root / "valid" / "_annotations.coco.json"
            data = json.loads(path.read_text(encoding="utf-8"))
            data["categories"] = [
                item for item in data["categories"]
                if item["name"] != "take_profit_add_button"
            ]
            path.write_text(json.dumps(data), encoding="utf-8")
            with self.assertRaisesRegex(DetectionDatasetError, "missing expected chart classes"):
                validate_dataset(root)

    def test_rejects_image_path_traversal(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            self._make_dataset(root)
            path = root / "train" / "_annotations.coco.json"
            data = json.loads(path.read_text(encoding="utf-8"))
            data["images"][0]["file_name"] = "../outside.png"
            path.write_text(json.dumps(data), encoding="utf-8")
            with self.assertRaisesRegex(DetectionDatasetError, "unsafe image path"):
                validate_dataset(root)

    def test_rejects_identical_image_content_across_splits(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            shared = (15, 25, 35)
            make_split(root, "train", "same1.png", 1, shared)
            make_split(root, "valid", "same2.png", 2, shared)
            make_split(root, "test", "test.png", 3, (70, 80, 90))
            with self.assertRaisesRegex(DetectionDatasetError, "identical image content"):
                validate_dataset(root)


if __name__ == "__main__":
    unittest.main()
