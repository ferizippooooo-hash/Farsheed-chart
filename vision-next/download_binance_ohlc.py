#!/usr/bin/env python3
"""Download and validate one Binance Spot monthly OHLC archive."""
from __future__ import annotations
import argparse, csv, hashlib, io, json, math, re, urllib.request, zipfile
from pathlib import Path

BASE = "https://data.binance.vision/data/spot/monthly/klines"

def _fetch(url: str) -> bytes:
    request = urllib.request.Request(url, headers={"User-Agent": "CHARTROO-Research/1.0"})
    with urllib.request.urlopen(request, timeout=60) as response:
        return response.read()

def _checksum_value(payload: bytes) -> str:
    text = payload.decode("utf-8", errors="strict").strip()
    if not text:
        raise ValueError("empty Binance checksum file")
    return text.split()[0].lower()

def normalize_kline_csv(raw_csv: bytes, output_csv: Path) -> int:
    source = csv.reader(io.StringIO(raw_csv.decode("utf-8-sig", errors="strict")))
    output_csv.parent.mkdir(parents=True, exist_ok=True)
    count = 0
    last_open_time = None
    with output_csv.open("w", newline="", encoding="utf-8") as target:
        writer = csv.writer(target)
        writer.writerow(["OpenTime", "Open", "High", "Low", "Close"])
        for line, row in enumerate(source, start=1):
            if len(row) < 5:
                raise ValueError(f"Binance kline row {line} has fewer than five columns")
            try:
                open_time = int(row[0])
                values = [float(row[i]) for i in range(1, 5)]
            except (TypeError, ValueError) as exc:
                raise ValueError(f"invalid timestamp or OHLC values in Binance row {line}") from exc
            if open_time < 0 or (last_open_time is not None and open_time <= last_open_time):
                raise ValueError(f"Binance open times must increase strictly at row {line}")
            if not all(math.isfinite(v) for v in values):
                raise ValueError(f"non-finite OHLC values in Binance row {line}")
            op, high, low, close = values
            if low > min(op, close) or high < max(op, close) or low > high:
                raise ValueError(f"inconsistent OHLC bounds at Binance row {line}")
            writer.writerow([open_time, *values])
            last_open_time = open_time
            count += 1
    if count < 12:
        output_csv.unlink(missing_ok=True)
        raise ValueError(f"archive contains only {count} valid rows")
    return count

def download_month(symbol: str, interval: str, year: int, month: int, output: Path) -> dict:
    if not symbol.isalnum() or not re.fullmatch(r"[1-9][0-9]*(?:s|m|h|d|w|mo)", interval):
        raise ValueError("invalid symbol or interval")
    if month < 1 or month > 12:
        raise ValueError("month must be between 1 and 12")
    filename = f"{symbol}-{interval}-{year}-{month:02d}.zip"
    base = f"{BASE}/{symbol}/{interval}/{filename}"
    archive = _fetch(base)
    checksum = _checksum_value(_fetch(base + ".CHECKSUM"))
    actual = hashlib.sha256(archive).hexdigest()
    if actual != checksum:
        raise ValueError(f"Binance archive SHA-256 mismatch: expected {checksum}, got {actual}")

    output.parent.mkdir(parents=True, exist_ok=True)
    partial = output.with_name(output.name + ".partial")
    partial.unlink(missing_ok=True)
    try:
        with zipfile.ZipFile(io.BytesIO(archive)) as bundle:
            csv_names = [name for name in bundle.namelist() if name.lower().endswith(".csv")]
            if len(csv_names) != 1:
                raise ValueError(f"expected exactly one CSV in archive, found {len(csv_names)}")
            rows = normalize_kline_csv(bundle.read(csv_names[0]), partial)
        partial.replace(output)
    except Exception:
        partial.unlink(missing_ok=True)
        raise
    return {
        "source": "Binance public Spot monthly klines", "symbol": symbol,
        "interval": interval, "year": year, "month": month,
        "archive": filename, "archive_sha256": actual, "rows": rows,
        "output_csv": str(output),
    }

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--symbol", default="BTCUSDT")
    parser.add_argument("--interval", default="1m")
    parser.add_argument("--year", type=int, required=True)
    parser.add_argument("--month", type=int, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    print(json.dumps(download_month(args.symbol.upper(), args.interval, args.year, args.month, args.output), indent=2))
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
