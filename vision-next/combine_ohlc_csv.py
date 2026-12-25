#!/usr/bin/env python3
"""Combine ordered monthly OHLC CSVs with strict timestamp continuity checks."""
from __future__ import annotations
import argparse,csv,hashlib,json,math
from pathlib import Path

def combine(inputs:list[Path],output:Path)->dict:
    if len(inputs)<2: raise ValueError("at least two monthly CSV files are required")
    output.parent.mkdir(parents=True,exist_ok=True); manifest=[]; total=0; last_open_time=None
    with output.open("w",newline="",encoding="utf-8") as dst:
        writer=csv.writer(dst); writer.writerow(["OpenTime","Open","High","Low","Close"])
        for path in inputs:
            if not path.is_file(): raise ValueError(f"missing input CSV: {path}")
            count=0
            with path.open(newline="",encoding="utf-8-sig") as src:
                reader=csv.DictReader(src)
                if not reader.fieldnames: raise ValueError(f"{path}: missing header")
                fields={x.strip().lower():x for x in reader.fieldnames}
                if any(k not in fields for k in ("opentime","open","high","low","close")): raise ValueError(f"{path}: requires OpenTime, Open, High, Low, Close")
                for line,row in enumerate(reader,start=2):
                    try: open_time=int(row[fields["opentime"]]); vals=[float(row[fields[k]]) for k in ("open","high","low","close")]
                    except (TypeError,ValueError) as e: raise ValueError(f"{path}:{line}: invalid timestamp or OHLC") from e
                    if open_time<0 or (last_open_time is not None and open_time<=last_open_time): raise ValueError(f"{path}:{line}: timestamps must increase strictly across all input files")
                    if not all(math.isfinite(x) for x in vals): raise ValueError(f"{path}:{line}: non-finite OHLC")
                    op,hi,lo,cl=vals
                    if lo>min(op,cl) or hi<max(op,cl) or lo>hi: raise ValueError(f"{path}:{line}: inconsistent OHLC")
                    writer.writerow([open_time,*vals]); last_open_time=open_time; count+=1
            if count<12: raise ValueError(f"{path}: only {count} rows")
            manifest.append({"file":path.name,"sha256":hashlib.sha256(path.read_bytes()).hexdigest(),"rows":count,"combined_row_start":total,"combined_row_end_exclusive":total+count})
            total+=count
    result={"schema":"chartroo-combined-ohlc-v1","chronological_order":"strictly increasing Binance OpenTime across all inputs","rows":total,"sources":manifest,"output_sha256":hashlib.sha256(output.read_bytes()).hexdigest()}
    output.with_suffix(".manifest.json").write_text(json.dumps(result,indent=2),encoding="utf-8"); return result

def main():
    p=argparse.ArgumentParser(description=__doc__); p.add_argument("--output",type=Path,required=True); p.add_argument("--inputs",type=Path,nargs="+",required=True); a=p.parse_args(); print(json.dumps(combine(a.inputs,a.output),indent=2))
if __name__=="__main__": main()
