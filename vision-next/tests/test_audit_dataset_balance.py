import json
import tempfile
import unittest
from pathlib import Path

from audit_dataset_balance import audit_dataset


class DatasetBalanceTests(unittest.TestCase):
    def make_split(self, root: Path, split: str, positive: int, negative: int):
        folder = root / split
        folder.mkdir(parents=True)
        images = [{"id": i + 1, "file_name": f"{i}.png", "width": 10, "height": 10}
                  for i in range(positive + negative)]
        annotations = [{"id": i + 1, "image_id": i + 1, "category_id": 1}
                       for i in range(positive)]
        (folder / "_annotations.coco.json").write_text(
            json.dumps({"images": images, "annotations": annotations}), encoding="utf-8"
        )

    def test_accepts_balanced_splits_and_reports_counts(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for split in ("train", "valid", "test"):
                self.make_split(root, split, positive=17, negative=3)
            report = audit_dataset(root, 0.14, 0.16)
            self.assertEqual(report["splits"]["train"]["negative_images"], 3)
            self.assertEqual(report["splits"]["test"]["positive_images"], 17)

    def test_rejects_negative_underrepresentation(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for split in ("train", "valid", "test"):
                self.make_split(root, split, positive=99, negative=1)
            with self.assertRaisesRegex(ValueError, "outside required range"):
                audit_dataset(root, 0.14, 0.16)

    def test_rejects_unknown_image_reference(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for split in ("train", "valid", "test"):
                self.make_split(root, split, positive=17, negative=3)
            path = root / "train" / "_annotations.coco.json"
            data = json.loads(path.read_text())
            data["annotations"][0]["image_id"] = 999
            path.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError, "unknown image"):
                audit_dataset(root, 0.14, 0.16)


if __name__ == "__main__":
    unittest.main()
