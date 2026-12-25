from __future__ import annotations

import csv
import tempfile
import unittest
from pathlib import Path

from download_binance_ohlc import normalize_kline_csv


class BinanceOhlcDownloaderTests(unittest.TestCase):
    def test_normalizes_exchange_rows_to_renderer_schema(self):
        raw = (
            "1735689600000,9640.7,9642.4,9640.6,9642.0,12.3,"
            "1735689659999,100.0,42,6.0,50.0,0\n"
        ) * 12
        with tempfile.TemporaryDirectory() as tmp:
            output = Path(tmp) / "btc.csv"
            count = normalize_kline_csv(raw.encode(), output)
            self.assertEqual(count, 12)
            with output.open(newline="") as stream:
                rows = list(csv.DictReader(stream))
            self.assertEqual(set(rows[0]), {"Open", "High", "Low", "Close"})
            self.assertEqual(rows[0]["Open"], "9640.7")
            self.assertEqual(rows[0]["Close"], "9642.0")

    def test_rejects_inconsistent_exchange_ohlc(self):
        raw = b"1735689600000,10,9,8,11,1,1735689659999,1,1,1,1,0\n"
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaises(ValueError):
                normalize_kline_csv(raw, Path(tmp) / "bad.csv")


if __name__ == "__main__":
    unittest.main()
