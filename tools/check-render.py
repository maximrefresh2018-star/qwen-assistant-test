"""Check actual ADB screenshots and capture timing from renderer framestats."""
import csv
from pathlib import Path
from PIL import Image, ImageChops
from statistics import median

root=Path("qa")
images=[Image.open(root/f"{n}.png").convert("RGB") for n in ("idle","idle_motion","listen","speak")]
assert all(i.size==images[0].size for i in images)
w,h=images[0].size
assert w>=300 and h>=500
crop=(int(w*.12),int(h*.22),int(w*.88),int(h*.67))
a,b=[i.crop(crop) for i in images[:2]]
motion=ImageChops.difference(a,b)
different=sum(1 for pixel in motion.getdata() if max(pixel)>12)
assert different>200,f"Only {different} changed pixels"
assert sum(1 for r,g,b in a.getdata() if r>90 and r>g*1.12 and g>b*1.2)>150,"No amber orb"
for state in images[2:]:
    assert ImageChops.difference(images[0],state).getbbox() is not None
rows=[]
ui=[]
header=None
for line in (root/"framestats.txt").read_text().splitlines():
    if line.startswith("Flags,") and "IntendedVsync," in line and "FrameCompleted," in line:
        header=next(csv.reader([line]))
    elif line.startswith("0,") and header:
        try:
            d=dict(zip(header,next(csv.reader([line]))))
            start=int(d["IntendedVsync"]);end=int(d["FrameCompleted"])
            if 0<end-start<1_000_000_000:
                rows.append((start,end))
                if "SyncQueued" in d and "DrawStart" in d:
                    issue=(int(d["SyncQueued"])-int(d["DrawStart"]))/1e6
                    if 0<=issue<1000: ui.append(issue)
        except (ValueError, KeyError): pass
rows=sorted(set(rows))
assert len(rows)>=15,f"Missing frame metrics, got {len(rows)}"
ms=sorted((e-s)/1e6 for s,e in rows)
fps=(len(rows)-1)/((rows[-1][0]-rows[0][0])/1e9) if rows[-1][0]>rows[0][0] else 0
assert fps>0
print(f"HENRY_RENDER_QA frames={len(rows)} median_ms={median(ms):.2f} p95_ms={ms[int(.95*(len(ms)-1))]:.2f} emulator_fps={fps:.1f} changed_pixels={different} ui_record_median_ms={median(ui) if ui else -1:.2f}")
