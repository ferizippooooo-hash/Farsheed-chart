import csv,tempfile,unittest
from pathlib import Path
from combine_ohlc_csv import combine

class CombineOhlcTests(unittest.TestCase):
    def write(self,path,start,base):
        with path.open("w",newline="") as f:
            w=csv.writer(f); w.writerow(["OpenTime","Open","High","Low","Close"])
            for i in range(12): w.writerow([start+i*60000,base+i,base+i+2,base+i-1,base+i+1])
    def test_preserves_input_order_and_source_ranges(self):
        with tempfile.TemporaryDirectory() as td:
            root=Path(td); a=root/"2026-10.csv"; b=root/"2026-11.csv"; out=root/"combined.csv"
            self.write(a,1000,100); self.write(b,1000+12*60000,200); result=combine([a,b],out)
            rows=list(csv.DictReader(out.open()))
            self.assertEqual(len(rows),24); self.assertEqual(float(rows[0]["Open"]),100); self.assertEqual(float(rows[12]["Open"]),200)
            self.assertEqual(result["sources"][1]["combined_row_start"],12)
    def test_rejects_out_of_order_months(self):
        with tempfile.TemporaryDirectory() as td:
            root=Path(td); a=root/"later.csv"; b=root/"earlier.csv"; self.write(a,2000000,100); self.write(b,1000,200)
            with self.assertRaisesRegex(ValueError,"timestamps must increase"): combine([a,b],root/"out.csv")
    def test_requires_multiple_months(self):
        with tempfile.TemporaryDirectory() as td:
            p=Path(td)/"one.csv"; self.write(p,1000,100)
            with self.assertRaisesRegex(ValueError,"at least two"): combine([p],Path(td)/"out.csv")
if __name__=="__main__": unittest.main()
