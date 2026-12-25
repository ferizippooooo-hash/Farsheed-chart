#!/usr/bin/env python3
"""Small offline end-to-end smoke test for the CHARTROO data pipeline."""
from __future__ import annotations
import csv, tempfile
from pathlib import Path
from render_ohlc_dataset import build_dataset
from render_negative_dataset import build_negative_dataset
from merge_coco_datasets import merge
from validate_dataset import validate_dataset
from audit_dataset_balance import audit_dataset

def main():
    with tempfile.TemporaryDirectory(prefix="chartroo-smoke-") as temp:
        root = Path(temp)
        source = root / "tiny_ohlc.csv"
        with source.open("w", newline="", encoding="utf-8") as handle:
            writer = csv.writer(handle)
            writer.writerow(["OpenTime", "Open", "High", "Low", "Close"])
            for index in range(12 * 60):
                open_price = 100.0 + index * 0.01
                close_price = open_price + (0.04 if index % 2 else -0.03)
                writer.writerow([
                    index, open_price, max(open_price, close_price) + 0.05,
                    min(open_price, close_price) - 0.05, close_price,
                ])

        positive = root / "positive"
        negative = root / "negative"
        combined = root / "combined"
        build_dataset(source, positive, window=12, width=256, height=192)
        build_negative_dataset(negative, per_kind_per_split=12)
        report = merge(
            [positive], negative, combined,
            negative_kinds={"dashboard_ui", "graphic_shapes", "non_candlestick_charts"},
            negative_fraction=0.09,
            max_positive_images_per_source_per_split=30,
        )
        validated = validate_dataset(combined)
        balance = audit_dataset(
            combined, minimum_negative_fraction=0.08, maximum_negative_fraction=0.11
        )
        if set(validated) != {"train", "valid", "test"}:
            raise RuntimeError("smoke test did not validate all three splits")
        if set(balance["splits"]) != {"train", "valid", "test"}:
            raise RuntimeError("smoke test did not audit all three splits")
        if report["splits"]["train"]["positive_images"] != 30:
            raise RuntimeError("smoke test did not enforce the per-source positive image cap")
        if not (combined / "dataset-manifest.json").is_file():
            raise RuntimeError("smoke test did not produce the combined manifest")

        # Simulate interruption after images were copied but before split markers survived.
        # The next merge must verify and reuse existing copies, then atomically rebuild the COCO files.
        for split in ("train", "valid", "test"):
            (combined / split / "merge-complete.json").unlink(missing_ok=True)
        rerun = merge(
            [positive], negative, combined,
            negative_kinds={"dashboard_ui", "graphic_shapes", "non_candlestick_charts"},
            negative_fraction=0.09,
            max_positive_images_per_source_per_split=30,
        )
        if rerun["splits"] != report["splits"]:
            raise RuntimeError("resumed merge changed the completed split summaries")
        print("CHARTROO_PIPELINE_SMOKE_TEST_PASSED")
        print("Smoke-test split summary:", rerun["splits"])

if __name__ == "__main__":
    main()
