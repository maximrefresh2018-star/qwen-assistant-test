# Henry 0.5.0 draft — UHD wide-contour variants
Pending user approval. Three actual GLSL previews in 2160 × 3840 were generated from the same
geometry with a different structural ribbon thickness factor. Each checked at six phases
including manual yaw/pitch and drive=1; measured width ratios: 89.3–93.1%, 89.6–93.2%, 89.7–93.4%.
No clipping. All use scale .89 and radius soft cap .047; secondary trace count reduced from
1437 to 617 ribbon segments. Each main luminous band is widened; to keep structure and
framing, supporting traces and the centre are not multiplied uniformly and edge widths are capped.
- #1 contour ×4: replace "mix(2.6,5.0" with "mix(2.2,4.0", ribbon halo "3.6)*0.25" with "4.1)*0.18".
- #2 contour ×5: current draft, mix(2.6,5.0), halo exp(-d*d*3.6)*.25.
- #3 contour ×6: replace "mix(2.6,5.0" with "mix(3.0,6.0", ribbon halo "3.6)*0.25" with "2.8)*0.34".
User also requested finger rotation: GL-thread HologramRotation supports drag in both axes,
inertia and cancellation; JVM self-check passed, full Android swipe still must be tested.
The Android draft allocates a real UHD 2160x3840 RGBA framebuffer on hardware that supports
it even if the screen has a different native resolution. On GPU allocation failure, app
falls back to native resolution without crashing; report that explicitly if it occurs.
Do not start release CI until user approves a variant. After approval test on actual emulator
with both 720x1600 and 2160x3840 displays, assert framebuffer log, no clipping, real mic,
touch log and render metrics. Measure actual FPS; do not claim 60 device FPS unless measured.
