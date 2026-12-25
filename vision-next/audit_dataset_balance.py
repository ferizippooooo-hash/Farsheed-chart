#!/usr/bin/env python3
"""Audit image-level balance and source metadata in a COCO candle dataset."""
from __future__ import annotations
import argparse, json
from pathlib import Path
SPLITS=("train","valid","test")

def audit_dataset(dataset_dir:Path,minimum_negative_fraction:float=0.14,
                  maximum_negative_fraction:float=0.16)->dict:
    if not 0 <= minimum_negative_fraction < maximum_negative_fraction < 1:
        raise ValueError("negative fraction bounds must satisfy 0 <= min < max < 1")
    report={"schema":"chartroo-dataset-balance-v2","target_negative_fraction":[minimum_negative_fraction,maximum_negative_fraction],"splits":{}}
    for split in SPLITS:
        path=dataset_dir/split/"_annotations.coco.json"
        if not path.is_file(): raise ValueError(f"missing annotation file: {path}")
        data=json.loads(path.read_text(encoding="utf-8")); images=data.get("images",[]); annotations=data.get("annotations",[])
        ids=[item.get("id") for item in images]
        if len(set(ids))!=len(ids): raise ValueError(f"{split}: duplicate image IDs")
        counts={image_id:0 for image_id in ids}
        for ann in annotations:
            image_id=ann.get("image_id")
            if image_id not in counts: raise ValueError(f"{split}: annotation references unknown image {image_id}")
            counts[image_id]+=1
        negative=sum(count==0 for count in counts.values()); positive=len(images)-negative
        fraction=negative/len(images) if images else 0.0
        report["splits"][split]={"images":len(images),"positive_images":positive,"negative_images":negative,
            "negative_fraction":round(fraction,6),"candle_instances":len(annotations),
            "mean_candles_per_positive_image":round(len(annotations)/positive,3) if positive else 0.0}
        if not images: raise ValueError(f"{split}: no images")
        if positive==0: raise ValueError(f"{split}: no positive candle images")
        if not minimum_negative_fraction <= fraction <= maximum_negative_fraction:
            raise ValueError(f"{split}: negative fraction {fraction:.3f} outside required range [{minimum_negative_fraction:.3f}, {maximum_negative_fraction:.3f}]")
    fractions=[report["splits"][s]["negative_fraction"] for s in SPLITS]
    report["max_split_fraction_spread"]=round(max(fractions)-min(fractions),6)
    return report

def main()->int:
    parser=argparse.ArgumentParser(description=__doc__); parser.add_argument("--dataset-dir",required=True,type=Path)
    parser.add_argument("--minimum-negative-fraction",type=float,default=0.14)
    parser.add_argument("--maximum-negative-fraction",type=float,default=0.16)
    args=parser.parse_args(); report=audit_dataset(args.dataset_dir,args.minimum_negative_fraction,args.maximum_negative_fraction)
    print(json.dumps({"status":"BALANCE_VALID",**report},indent=2)); return 0
if __name__=="__main__": raise SystemExit(main())
