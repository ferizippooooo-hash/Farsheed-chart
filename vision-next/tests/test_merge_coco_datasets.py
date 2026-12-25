import json, tempfile, unittest
from pathlib import Path
from PIL import Image
from merge_coco_datasets import merge
from validate_dataset import validate_dataset

class MergeCocoTests(unittest.TestCase):
    def make_dataset(self,root:Path,negative:bool,color):
        for index,split in enumerate(("train","valid","test")):
            folder=root/split; folder.mkdir(parents=True)
            # Distinct fixtures per split are required: the merger correctly
            # rejects identical image bytes leaking across train/valid/test.
            split_color=(color[0],color[1],color[2])
            name=f"{split}.png"
            image_fixture=Image.new("RGB",(16,16),split_color)
            # Encode the split index into a pixel pattern so each split has
            # distinct bytes even if a future palette change reuses a color.
            image_fixture.putpixel((index,index),((index+1)*31%256,color[1],color[2]))
            image_fixture.save(folder/name)
            image={"id":1,"file_name":name,"width":16,"height":16}
            anns=[]
            if negative: image["negative_type"]="dashboard_ui"
            else:
                anns=[{"id":1,"image_id":1,"category_id":1,"bbox":[2,2,4,4],"area":16,"iscrowd":0,"segmentation":[[2,2,6,2,6,6,2,6]]}]
            data={"images":[image],"annotations":anns,"categories":[{"id":1,"name":"candlestick"}]}
            (folder/"_annotations.coco.json").write_text(json.dumps(data))
    def test_merges_positive_and_empty_negative_images(self):
        with tempfile.TemporaryDirectory() as td:
            root=Path(td); pos=root/"pos"; neg=root/"neg"; out=root/"merged"
            self.make_dataset(pos,False,(255,0,0)); self.make_dataset(neg,True,(0,0,255))
            report=merge([pos],neg,out,negative_fraction=0.50); validated=validate_dataset(out)
            self.assertEqual(report["splits"]["train"]["images"],2)
            self.assertEqual(report["splits"]["train"]["candle_instances"],1)
            self.assertEqual(report["splits"]["train"]["negative_images"],1)
            self.assertEqual(validated["valid"]["empty_annotation_images"],1)
    def test_rejects_duplicate_image_content_across_sources(self):
        with tempfile.TemporaryDirectory() as td:
            root=Path(td); pos=root/"pos"; neg=root/"neg"; out=root/"merged"
            self.make_dataset(pos,False,(255,0,0)); self.make_dataset(neg,True,(255,0,0))
            with self.assertRaisesRegex(ValueError,"duplicate image content"): merge([pos],neg,out,negative_fraction=0.50)
if __name__=="__main__": unittest.main()
