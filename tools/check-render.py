"""Check actual ADB screenshots and capture timing from renderer framestats."""
import csv
from pathlib import Path
from PIL import Image, ImageChops, ImageFilter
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
assert different>w*h*.015,f"Insufficient visible motion: {different} changed pixels"
assert sum(1 for r,g,b in a.getdata() if r>90 and r>g*1.12 and g>b*1.2)>150,"No amber orb"
for state in images[2:]:
    assert ImageChops.difference(images[0],state).getbbox() is not None
# Corners and regions above/below the centered sphere must remain solid black.
for image in images:
    for box in ((0,0,w,int(h*.16)),(0,int(h*.84),w,h)):
        pixels=image.crop(box)
        assert not any(max(rgb)>5 for rgb in pixels.getdata()), "Unexpected UI or background outside hologram"
# Three-pixel highlights prove the circuit ribbons are substantial;
# simple one-pixel lines cannot satisfy this check.
thick=[]
for im in images:
    mask=Image.new("L",im.size)
    mask.putdata([255 if r>110 and g>38 and r>g*1.1 else 0 for r,g,b in im.getdata()])
    thick.append(sum(v>0 for v in mask.filter(ImageFilter.MinFilter(3)).getdata()))
assert min(thick)>w*h*.0015,f"Too few broad luminous regions: {thick}"
import re
rates=[float(m) for m in re.findall(r"HENRY_GPU_FPS=([0-9.]+)",(root/"gpu-render.txt").read_text())]
assert rates and min(rates)>0, "Missing GPU render timing"
print(f"HENRY_RENDER_QA emulator_gpu_fps={median(rates):.1f} samples={len(rates)} changed_pixels={different} thick_pixels={min(thick)} clean_black_background=true")
