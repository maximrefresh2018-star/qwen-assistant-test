"""Check actual ADB screenshots and capture timing from renderer framestats."""
import csv, sys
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
# Five-pixel highlights prove the circuit ribbons are substantial;
# simple one-pixel lines cannot satisfy this check.
thick=[]
for im in images:
    mask=Image.new("L",im.size)
    mask.putdata([255 if r>110 and g>38 and r>g*1.1 else 0 for r,g,b in im.getdata()])
    thick.append(sum(v>0 for v in mask.filter(ImageFilter.MinFilter(5)).getdata()))
assert min(thick)>w*h*.0018,f"Too few broad luminous regions: {thick}"
# Full circle: every image must have black margins on all sides and
# the luminous sphere spans the major part of the narrow display dimension.
spans=[]
for im in images:
    bbox=im.getchannel("R").point(lambda x: 255 if x>16 else 0).getbbox()
    assert bbox is not None
    x0,y0,x1,y1=bbox
    margin=int(min(w,h)*.01)
    assert x0>=margin and y0>=margin and x1<=w-margin and y1<=h-margin, f"Clipped orb: {bbox}"
    spans.append((x1-x0)/w)
assert min(spans)>.82,f"Orb too small: {spans}"
hi=Image.open(root/"uhd.png").convert("RGB")
assert hi.size==(2160,3840),f"Unexpected native UHD test surface {hi.size}"
box=hi.getchannel("R").point(lambda x:255 if x>16 else 0).getbbox()
assert box and box[0]>=21 and box[2]<=2139 and box[1]>=21 and box[3]<=3819,f"UHD orb clipped: {box}"
assert (box[2]-box[0])/2160>.82,f"UHD orb too small: {box}"
log=(root/"gpu-render.txt").read_text()
assert "HENRY_NEURAL_PACKETS=36" in log, "Neural packet buffer missing"
assert "HENRY_INTERNAL_FRAMEBUFFER=2160x3840" in log,"Renderer did not allocate real 4K"
import re
touch=(root/"touch-rotation.txt").read_text()
events=re.findall(r"HENRY_TOUCH_ROTATION yaw=([-0-9.Ee+]+) pitch=([-0-9.Ee+]+)",touch)
assert any(abs(float(y))>.1 and abs(float(p))>.1 for y,p in events),"Two-axis swipe did not rotate"
rates=[float(m) for m in re.findall(r"HENRY_GPU_FPS=([0-9.]+)",(root/"gpu-render.txt").read_text())]
assert rates and min(rates)>0, "Missing GPU render timing"
print(f"HENRY_RENDER_QA emulator_gpu_fps={median(rates):.1f} samples={len(rates)} changed_pixels={different} thick_pixels={min(thick)} clean_black_background=true internal_4k=true surface_4k=true touch_rotation=true width_ratio={min(spans):.3f}")
