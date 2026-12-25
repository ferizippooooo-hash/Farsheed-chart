#!/usr/bin/env python3
"""Merge positive candle-mask and deterministically balanced empty-mask COCO splits."""
from __future__ import annotations
import argparse, hashlib, json, random, shutil
from pathlib import Path
SPLITS=("train","valid","test")

def merge(positive_dirs:list[Path], negative_dir:Path, output:Path,
          negative_kinds:set[str]|None=None, negative_fraction:float=0.15,
          seed:int=20261225)->dict:
    if not positive_dirs: raise ValueError("at least one positive dataset is required")
    if not 0 < negative_fraction < 1: raise ValueError("negative_fraction must be between 0 and 1")
    negative_kinds = negative_kinds or {"dashboard_ui","graphic_shapes","non_candlestick_charts"}
    manifest={"schema":"chartroo-combined-coco-v2","synthetic_only":True,
              "negative_fraction_target":negative_fraction,"negative_sampling_seed":seed,
              "sources":[],"splits":{}}
    global_hashes={}
    for split in SPLITS:
        out=output/split; out.mkdir(parents=True,exist_ok=True)
        images=[]; anns=[]; seen_names=set(); image_id=1; ann_id=1; split_hashes=set()
        positive_sources=[]
        for root in positive_dirs:
            ann_path=root/split/"_annotations.coco.json"
            if not ann_path.is_file(): raise ValueError(f"missing {ann_path}")
            data=json.loads(ann_path.read_text(encoding="utf-8"))
            cats=data.get("categories",[])
            if len(cats)!=1 or cats[0].get("name")!="candlestick": raise ValueError(f"{ann_path}: expected candlestick category")
            if not data.get("annotations"): raise ValueError(f"{ann_path}: positive dataset has no candle annotations")
            positive_sources.append((root,data))
        positive_count=sum(len(data.get("images",[])) for _,data in positive_sources)
        required_negatives=round(positive_count*negative_fraction/(1-negative_fraction))
        neg_path=negative_dir/split/"_annotations.coco.json"
        if not neg_path.is_file(): raise ValueError(f"missing {neg_path}")
        neg_data=json.loads(neg_path.read_text(encoding="utf-8"))
        if neg_data.get("annotations"): raise ValueError("negative dataset must have empty annotations")
        pool=[item for item in neg_data.get("images",[]) if item.get("negative_type") in negative_kinds]
        if len(pool)<required_negatives:
            raise ValueError(f"{split}: need {required_negatives} negatives for target {negative_fraction:.1%}, only {len(pool)} available; increase negative generation")
        rng=random.Random(seed+SPLITS.index(split))
        selected_negatives=sorted(rng.sample(pool,required_negatives),key=lambda item:(item.get("negative_type",""),item["file_name"]))
        sources=[("positive",root,data,data.get("images",[])) for root,data in positive_sources]
        sources.append(("negative",negative_dir,neg_data,selected_negatives))
        for kind,root,data,selected_items in sources:
            ann_path=root/split/"_annotations.coco.json"
            id_map={}
            for item in selected_items:
                old_id=item["id"]; filename=item["file_name"]; src=(root/split/filename).resolve()
                if not src.is_relative_to((root/split).resolve()) or not src.is_file(): raise ValueError(f"unsafe or missing image: {src}")
                digest=hashlib.sha256(src.read_bytes()).hexdigest()
                if digest in split_hashes or digest in global_hashes: raise ValueError(f"duplicate image content across merged splits: {src}")
                split_hashes.add(digest); global_hashes[digest]=split
                new_name=f"{kind}_{len(images)+1:07d}_{Path(filename).name}"
                if new_name in seen_names: raise ValueError(f"duplicate output filename: {new_name}")
                seen_names.add(new_name); shutil.copy2(src,out/new_name)
                new_item=dict(item); new_item.update({"id":image_id,"file_name":new_name,"source_dataset_type":kind})
                images.append(new_item); id_map[old_id]=image_id; image_id+=1
            for ann in data.get("annotations",[]):
                if ann["image_id"] not in id_map: continue
                new_ann=dict(ann); new_ann.update({"id":ann_id,"image_id":id_map[ann["image_id"]],"category_id":1}); anns.append(new_ann); ann_id+=1
        coco={"info":{"description":"CHARTROO merged candle segmentation dataset","synthetic":True},
              "licenses":[],"images":images,"annotations":anns,
              "categories":[{"id":1,"name":"candlestick","supercategory":"financial_chart"}]}
        (out/"_annotations.coco.json").write_text(json.dumps(coco,indent=2),encoding="utf-8")
        neg_count=len(selected_negatives)
        manifest["splits"][split]={"images":len(images),"positive_images":positive_count,
            "candle_instances":len(anns),"negative_images":neg_count,
            "negative_fraction":neg_count/len(images)}
    manifest["sources"]=[{"type":"positive","path":str(p)} for p in positive_dirs]+[
        {"type":"negative","path":str(negative_dir),"included_kinds":sorted(negative_kinds)}]
    output.mkdir(parents=True,exist_ok=True); (output/"dataset-manifest.json").write_text(json.dumps(manifest,indent=2),encoding="utf-8")
    return manifest

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--positive-datasets",type=Path,nargs="+",required=True)
    p.add_argument("--negative-dataset",type=Path,required=True)
    p.add_argument("--negative-kinds",nargs="+",default=["dashboard_ui","graphic_shapes","non_candlestick_charts"])
    p.add_argument("--negative-fraction",type=float,default=0.15)
    p.add_argument("--seed",type=int,default=20261225)
    p.add_argument("--output",type=Path,required=True)
    a=p.parse_args()
    print(json.dumps(merge(a.positive_datasets,a.negative_dataset,a.output,set(a.negative_kinds),a.negative_fraction,a.seed),indent=2))
if __name__=="__main__": main()
