#!/usr/bin/env python3
"""Download the public Space307 chart dataset v43 in COCO detection format.

The API key is used only to download the dataset. It is not embedded in CHARTROO,
committed to the repository, or used during local inference.
"""

from __future__ import annotations

import argparse
import os
from pathlib import Path

from roboflow import Roboflow


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--version", type=int, default=43)
    parser.add_argument("--output", type=Path, default=Path("datasets/space307-v43"))
    args = parser.parse_args()

    api_key = os.environ.get("ROBOFLOW_API_KEY")
    if not api_key:
        raise SystemExit(
            "ROBOFLOW_API_KEY_REQUIRED: set a Roboflow API key for the one-time "
            "public dataset download. No key is needed for subsequent local training/inference."
        )

    args.output.parent.mkdir(parents=True, exist_ok=True)
    rf = Roboflow(api_key=api_key)
    project = rf.workspace("space307").project("chart-ct0xd")
    version = project.version(args.version)
    dataset = version.download("coco", location=str(args.output))
    print(f"SPACE307_DATASET_READY: {dataset.location}")
    print("Dataset license: CC BY 4.0; retain attribution and license notices.")
    print("This is a bounding-box detection dataset, not per-candle segmentation masks.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
