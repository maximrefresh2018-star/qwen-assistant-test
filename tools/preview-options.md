# Henry 0.5.0 draft — UHD choices
Pending user approval. The three previews were rendered at 2160 × 3840
using the actual GLSL and generated geometry (EGL), not AI image generation.
Each was checked across six sampled rotational phases, including drive=1.
Variant 1 (sharp): scale .85; ribbon filament .06, halo exp(-d*d*3.7)*.32;
point halo exp(-d*d*5.2)*.35. Sampled span 84.0–88.8%.
Variant 2 (detail): current draft source; scale .87; filament .14,
ribbon halo exp(-d*d*2.7)*.45; point halo exp(-d*d*4.3)*.46.
Sampled span 86.1–91.0%.
Variant 3 (soft gold, recommended): scale .89; change orientation soft
radius from .075*excess/(.075+excess) to .047*excess/(.047+excess);
ribbon halo exp(-d*d*2.1)*.60, filament .22; point halo exp(-d*d*3.1)*.63
and glint*vHeat*.30. Sampled span 88.1–92.9%.
Preserve the accepted variant's geometry and glow, validate actual Android
screenshots at 720x1600 and 2160x3840, verify the internal target is UHD
on *both*, report real emulator performance (not phone FPS).
No release build is triggered from this draft branch.
