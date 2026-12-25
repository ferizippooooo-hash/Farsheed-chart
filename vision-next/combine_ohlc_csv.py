#!/usr/bin/env python3
"""Combine ordered monthly OHLC CSVs with streaming hashes and atomic outputs."""
from __future__ import annotations
import argparse, csv, hashlib, json, math, os
from pathlib import Path

def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()

def combine(inputs: list[Path], output: Path) -> dict:
    if len(inputs) < 2:
        raise ValueError("at least two monthly CSV files are required")
    output.parent.mkdir(parents=True, exist_ok=True)
    partial = output.with_name(output.name + ".partial")
    partial.unlink(missing_ok=True)
    manifest_sources = []
    total = 0
    last_open_time = None
    try:
        with partial.open("w", newline="", encoding="utf-8") as dst:
            writer = csv.writer(dst)
            writer.writerow(["OpenTime", "Open", "High", "Low", "Close"])
            for path in inputs:
                if not path.is_file():
                    raise ValueError(f"missing input CSV: {path}")
                count = 0
                with path.open(newline="", encoding="utf-8-sig") as src:
                    reader = csv.DictReader(src)
                    if not reader.fieldnames:
                        raise ValueError(f"{path}: missing header")
                    fields = {name.strip().lower(): name for name in reader.fieldnames}
                    if any(key not in fields for key in ("opentime", "open", "high", "low", "close")):
                        raise ValueError(f"{path}: requires OpenTime, Open, High, Low, Close")
                    for line, row in enumerate(reader, start=2):
                        try:
                            open_time = int(row[fields["opentime"]])
                            values = [float(row[fields[key]]) for key in ("open", "high", "low", "close")]
                        except (TypeError, ValueError) as exc:
                            raise ValueError(f"{path}:{line}: invalid timestamp or OHLC") from exc
                        if open_time < 0 or (last_open_time is not None and open_time <= last_open_time):
                            raise ValueError(f"{path}:{line}: timestamps must increase strictly across all input files")
                        if not all(math.isfinite(value) for value in values):
                            raise ValueError(f"{path}:{line}: non-finite OHLC")
                        op, high, low, close = values
                        if low > min(op, close) or high < max(op, close) or low > high:
                            raise ValueError(f"{path}:{line}: inconsistent OHLC")
                        writer.writerow([open_time, *values])
                        last_open_time = open_time
                        count += 1
                if count < 12:
                    raise ValueError(f"{path}: only {count} rows")
                manifest_sources.append({
                    "file": path.name, "sha256": sha256_file(path), "rows": count,
                    "combined_row_start": total, "combined_row_end_exclusive": total + count,
                })
                total += count
        partial.replace(output)
    except Exception:
        partial.unlink(missing_ok=True)
        raise

    result = {
        "schema": "chartroo-combined-ohlc-v1",
        "chronological_order": "strictly increasing Binance OpenTime across all inputs",
        "rows": total, "sources": manifest_sources, "output_sha256": sha256_file(output),
    }
    manifest_path = output.with_suffix(".manifest.json")
    manifest_tmp = manifest_path.with_name(manifest_path.name + ".partial")
    manifest_tmp.write_text(json.dumps(result, indent=2), encoding="utf-8")
    manifest_tmp.replace(manifest_path)
    return result

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--inputs", type=Path, nargs="+", required=True)
    args = parser.parse_args()
    print(json.dumps(combine(args.inputs, args.output), indent=2))

if __name__ == "__main__":
    main()
