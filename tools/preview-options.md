# Henry 0.5.0 — cinematic UHD draft (pending approval)
User approved size, rejected square slabs and requested volumetric golden dust and waves.
Studied the reference provided, actual visual frames from
https://rutube.ru/video/5f3a09fb759c89b744418a8c6012c17e/ (muted),
and artist Matt Ebb's stills and technical description
https://mattebb.cargo.site/Avengers-Age-of-Ultron
plus VFX supervisor interview https://www.fxguide.com/fxfeatured/casting-the-vendors-on-avengers/.
Use original procedural geometry; no film images, video or soundtrack in the application.

Two actual 2160 × 3840 EGL previews, checked across six manual-rotation angles and drive levels.
#1 (volume and transparency): current source.
#2 (dust and bright waves): replace in TUBE_FRAGMENT "0.29+ink" with "0.35+ink",
"rim*(0.18+0.44*lanes)" with "rim*(0.22+0.58*lanes)";
POINT_FRAGMENT "0.61+0.48*cloudNoise" with "0.93+0.62*cloudNoise";
RIBBON_FRAGMENT "2.7)*0.35" with "2.1)*0.46".
Both maintain .89 framing; sampled visible widths 90.5–93.6% and 90.6–93.7%.
Tube arcs are actual curved meshes with rounded tapered ends, surface channels,
depth-weighted transparency, and traveling light pulse. The fog and particles
are emitted in 3D and react to time/audio. No square slab structures.
Two-axis drag and inertia: pure Java self-check passed, full Android swipe still must be tested.
The Android draft allocates a real UHD 2160x3840 RGBA framebuffer on hardware that supports
it even if the screen has a different native resolution. On GPU allocation failure, app
falls back to native resolution without crashing; report that explicitly if it occurs.
Do not start release CI until user approves a variant. After approval test on actual emulator
with both 720x1600 and 2160x3840 displays, assert framebuffer log, no clipping, real mic,
touch log and render metrics. Measure actual FPS; do not claim 60 device FPS unless measured.

## Latest user-directed compact revision
User clarified that “denser” means closer to the core rather than adding lines.
Current source is the compact revision of variant #1. Main radii shifted inward,
outer .94 veil and dust retain 90.5–92.5% short-side visible coverage (six 4K samples).
Images Compact-1-4K.png and Compact-4-4K.png show the same 3D model in two phases,
including manual yaw/pitch. Await user approval before launching release CI.

## Approved compact geometry plus neural motion
User approved compact core and requested drifting neurons/photons. This is the chosen release
geometry, not a new unapproved style. 12 local clusters, 36 short three-dimensional paths,
36 moving signal heads plus three trailing photons per path; the renderer draws these from
the GPU time uniform, with fading ends. Sampled 4K width still 90.5–92.5%.
Latest previews Neural-1-4K.png and Neural-4-4K.png match this source.
Release version 0.5.0 (versionCode 6), unchanged package com.henry.assistant, owner signature.
