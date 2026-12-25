#!/usr/bin/env python3
"""Run the COCO-pretrained RF-DETR-Seg-2XLarge on held-out chart screenshots.

This is a runtime smoke test only. COCO weights are not candle-trained.
"""

from __future__ import annotations

import argparse
import json
import time
from pathlib import Path

import numpy as np
from PIL import Image
from rfdetr import RFDETRSeg2XLarge


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--images", type=Path, required=True)
    parser.add_argument("--output-dir", type=Path, required=True)
    parser.add_argument("--threshold", type=float, default=0.25)
    parser.add_argument("--weights", type=Path, default=None)
    args = parser.parse_args()

    image_paths = sorted(
        p for p in args.images.iterdir()
        if p.is_file() and p.suffix.lower() in {".png", ".jpg", ".jpeg", ".webp"}
    )
    if not image_paths:
        raise SystemExit(f"No supported images found in {args.images}")

    args.output_dir.mkdir(parents=True, exist_ok=True)
    # None explicitly disables pretrained weights in RF-DETR and silently creates
    # a random-initialized model. Use the package's published checkpoint by default.
    model = (
        RFDETRSeg2XLarge(pretrain_weights=str(args.weights))
        if args.weights
        else RFDETRSeg2XLarge()
    )

    results = []
    for image_path in image_paths:
        started = time.perf_counter()
        detections = model.predict(str(image_path), threshold=args.threshold)
        elapsed_ms = (time.perf_counter() - started) * 1000

        with Image.open(image_path) as source:
            source_rgb = source.convert("RGB")
            width, height = source_rgb.size
            overlay = np.asarray(source_rgb).copy()

        masks = detections.mask
        count = len(detections)
        mask_count = 0 if masks is None else int(len(masks))
        if masks is not None:
            for mask in masks:
                if mask.shape != (height, width):
                    raise RuntimeError(
                        f"{image_path.name}: mask shape {mask.shape} != {(height, width)}"
                    )
                visible = np.asarray(mask, dtype=bool)
                overlay[visible] = (
                    0.55 * overlay[visible] + 0.45 * np.array([0, 210, 170])
                ).astype(np.uint8)

        overlay_path = args.output_dir / f"{image_path.stem}.overlay.png"
        Image.fromarray(overlay).save(overlay_path)

        boxes = []
        for i in range(count):
            boxes.append({
                "xyxy": [float(v) for v in detections.xyxy[i].tolist()],
                "confidence": float(detections.confidence[i]),
                "class_id": int(detections.class_id[i]),
                "mask_pixels": int(np.asarray(masks[i]).sum()) if masks is not None else 0,
            })

        results.append({
            "image": image_path.name,
            "width": width,
            "height": height,
            "detections": count,
            "masks": mask_count,
            "elapsed_ms": round(elapsed_ms, 2),
            "predictions": boxes,
            "overlay": overlay_path.name,
        })
        print(
            f"SMOKE_OK image={image_path.name} detections={count} "
            f"masks={mask_count} elapsed_ms={elapsed_ms:.2f}"
        )

    report = {
        "model": "RF-DETR-Seg-2XLarge",
        "weights": "COCO-pretrained" if args.weights is None else str(args.weights),
        "threshold": args.threshold,
        "purpose": "runtime smoke test only; not candlestick accuracy",
        "images": results,
    }
    report_path = args.output_dir / "smoke-report.json"
    report_path.write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(f"SMOKE_REPORT: {report_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
