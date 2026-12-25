#!/usr/bin/env python3
"""Merge positive candle-mask and empty-annotation negative COCO splits."""
from __future__ import annotations
import argparse, hashlib, json, shutil
from pathlib import Path
SPLITS=("train","valid","test")

def merge(positive_dirs:list[Path], negative_dir:Path, output:Path, negative_kinds:set[str]|None=None)->dict:
    if not positive_dirs: raise ValueError("at least one positive dataset is required")
    negative_kinds = negative_kinds or {"dashboard_ui","graphic_shapes"}
    manifest={"schema":"chartroo-combined-coco-v1","synthetic_only":True,"sources":[],"splits":{}}
    global_hashes={}
    for split in SPLITS:
        out=output/split; out.mkdir(parents=True,exist_ok=True)
        images=[]; anns=[]; seen_names=set(); image_id=1; ann_id=1; split_hashes=set()
        sources=[("positive",p) for p in positive_dirs]+[("negative",negative_dir)]
        for kind,root in sources:
            ann_path=root/split/"_annotations.coco.json"
            if not ann_path.is_file(): raise ValueError(f"missing {ann_path}")
            data=json.loads(ann_path.read_text(encoding="utf-8"))
            cats=data.get("categories",[])
            if len(cats)!=1 or cats[0].get("name")!="candlestick": raise ValueError(f"{ann_path}: expected candlestick category")
            if kind=="negative" and data.get("annotations"): raise ValueError("negative dataset must have empty annotations")
            id_map={}
            selected_items=data.get("images",[])
            if kind=="negative":
                selected_items=[item for item in selected_items if item.get("negative_type") in negative_kinds]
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
                if ann["image_id"] not in id_map: raise ValueError(f"orphan annotation in {ann_path}")
                new_ann=dict(ann); new_ann.update({"id":ann_id,"image_id":id_map[ann["image_id"]],"category_id":1}); anns.append(new_ann); ann_id+=1
        coco={"info":{"description":"CHARTROO merged candle segmentation dataset","synthetic_only":True},"licenses":[],"images":images,"annotations":anns,"categories":[{"id":1,"name":"candlestick","supercategory":"financial_chart"}]}
        (out/"_annotations.coco.json").write_text(json.dumps(coco,indent=2),encoding="utf-8")
        manifest["splits"][split]={"images":len(images),"candle_instances":len(anns),"negative_images":sum(x["source_dataset_type"]=="negative" for x in images)}
    manifest["sources"]=[{"type":"positive","path":str(p)} for p in positive_dirs]+[{"type":"negative","path":str(negative_dir),"included_kinds":sorted(negative_kinds)}]
    output.mkdir(parents=True,exist_ok=True); (output/"dataset-manifest.json").write_text(json.dumps(manifest,indent=2),encoding="utf-8")
    return manifest

def main():
    p=argparse.ArgumentParser(description=__doc__); p.add_argument("--positive-datasets",type=Path,nargs="+",required=True); p.add_argument("--negative-dataset",type=Path,required=True); p.add_argument("--negative-kinds",nargs="+",default=["dashboard_ui","graphic_shapes"]); p.add_argument("--output",type=Path,required=True); a=p.parse_args(); print(json.dumps(merge(a.positive_datasets,a.negative_dataset,a.output,set(a.negative_kinds)),indent=2))
if __name__=="__main__": main()
