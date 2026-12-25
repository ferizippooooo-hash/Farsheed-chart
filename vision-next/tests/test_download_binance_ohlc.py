from __future__ import annotations
import csv, tempfile, unittest
from pathlib import Path
from download_binance_ohlc import normalize_kline_csv

class BinanceOhlcDownloaderTests(unittest.TestCase):
    def test_normalizes_exchange_rows_and_preserves_open_time(self):
        rows=[]
        for i in range(12):
            rows.append(f"{1735689600000+i*60000},9640.7,9642.4,9640.6,9642.0,12.3,1735689659999,100.0,42,6.0,50.0,0")
        with tempfile.TemporaryDirectory() as tmp:
            output=Path(tmp)/"btc.csv"; count=normalize_kline_csv(("\n".join(rows)+"\n").encode(),output)
            self.assertEqual(count,12)
            with output.open(newline="") as stream: parsed=list(csv.DictReader(stream))
            self.assertEqual(set(parsed[0]),{"OpenTime","Open","High","Low","Close"})
            self.assertEqual(parsed[0]["OpenTime"],"1735689600000")
            self.assertEqual(parsed[0]["Open"],"9640.7"); self.assertEqual(parsed[0]["Close"],"9642.0")
    def test_rejects_non_monotonic_open_times(self):
        raw=("1735689600000,10,12,9,11,1,1735689659999,1,1,1,1,0\n"*12).encode()
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaisesRegex(ValueError,"strictly increasing"): normalize_kline_csv(raw,Path(tmp)/"bad.csv")
    def test_rejects_inconsistent_exchange_ohlc(self):
        raw=b"1735689600000,10,9,8,11,1,1735689659999,1,1,1,1,0\n"
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaises(ValueError): normalize_kline_csv(raw,Path(tmp)/"bad.csv")
if __name__=="__main__": unittest.main()
