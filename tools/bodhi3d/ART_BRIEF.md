# Bodhi in 3D: art brief

What to make for the 3D meditation screen. Make the files below, put them in
`Downloads/bodhi3d/`, and Claude puts them into the app. You don't need
Blender: size, position and where Bodhi sits are all fixed up in code.

## Style for everything

Use the same style as the existing Bodhi badges, so the 3D scenes match the
rest of the app. Add this to every prompt:

> stylized, hand-painted textures, cute chibi game art, soft warm lighting,
> clean shapes, vibrant colours, mobile game quality

## Which tool for what

| Asset | Tool | Why |
|---|---|---|
| Bodhi, islands, rocks | **Meshy** (meshy.ai) or **Tripo** (tripo3d.ai): *Image to 3D* | Gives textured models from a picture |
| Skies | **Skybox AI** (skybox.blockadelabs.com) | 360° panoramas |
| Concept pictures | Whatever you used for the Bodhi art | Image-to-3D looks much better than text-to-3D |

**Licence:** this goes into an app you sell, so check that your plan on each
tool allows commercial use. Free plans often don't, or they require
attribution.

## The workflow for each model

1. Make a **concept picture** in your image tool: one object, centred, full
   body, plain white or grey background, 3/4 view from slightly above.
2. In Meshy or Tripo choose **Image to 3D**, upload it, and turn texturing on.
3. Pick the best result and **remesh** it to the triangle budget below.
4. Export as **GLB** with textures embedded, at **2K (2048)** texture size.

## 1. Bodhi: `bodhi.glb` (most important)

- Start from the **Novice Monk badge** picture: crop Bodhi only, and remove the
  island and background.
- Seated in lotus pose, hands in lap, eyes closed, facing the camera.
- Budget: up to **30,000 triangles**.
- Optional later: one Bodhi per element (`bodhi_earth.glb`, `bodhi_fire.glb`)
  if you want him to look more elemental as he ranks up.

## 2. Islands: `island_novice.glb`, `island_earth.glb`, `island_fire.glb`

One floating island per element. A flat-ish spot in the front centre is where
Bodhi sits, and the jagged rock hangs underneath, as in your sketch.
Budget: up to **60,000 triangles** each.

Concept prompts (add the style line):

- **Novice:** *a small floating island, a grassy uneven top with tiny
  flowers and a small pink blossom tree at the back, a flat mossy meditation
  spot in the front centre, a jagged earthy rock cone hanging underneath,
  isolated, plain background*
- **Earth:** *a small floating island of grey stone, rocky uneven top with
  standing stone pillars and boulders around the edge, a flat round
  meditation stone in the front centre, a jagged rock cone hanging underneath,
  isolated, plain background*
- **Fire:** *a small floating island of dark volcanic basalt, a small lava
  mountain at the back with a glowing crater and lava streams, glowing orange
  cracks in the ground, a flat dark meditation stone in the front centre, a
  jagged rock cone with glowing lava veins hanging underneath, isolated, plain
  background*

Higher ranks inside an element get more floating rocks and flames, added in
code, so three islands are enough for now. Separate islands per rank can come
later if you want them.

## 3. Floating rocks: `rock_novice.glb`, `rock_earth.glb`, `rock_fire.glb`

Small chunks that drift around the island. Up to **5,000 triangles** each.

- *a small floating chunk of earthy rock with grass on top, isolated*, plus
  the same with grey stone, and with dark basalt with glowing lava cracks.

## 4. Skies: `sky_novice.jpg`, `sky_earth.jpg`, `sky_fire.jpg`

From Skybox AI, as an **equirectangular** image at 4K (4096×2048) or more.
Pick a stylized or anime style. Don't include an island; the sky only.

- **Novice:** *soft dawn sky above a sea of fluffy clouds, peach horizon,
  lavender and blue sky, distant floating islands, peaceful*
- **Earth:** *dusk sky above endless canyons and stone mesas far below, teal
  sky turning amber at the horizon, first stars, distant floating rocks*
- **Fire:** *dark crimson sky above a volcanic land far below, glowing lava
  rivers, ash clouds, drifting embers, orange glow at the horizon*

## 5. Flames (fire ranks)

Nothing to make for now: flames and embers work better as glowing particle
effects done in code than as 3D models.

## Checklist

- [ ] `bodhi.glb`
- [ ] `island_novice.glb`, `island_earth.glb`, `island_fire.glb`
- [ ] `rock_novice.glb`, `rock_earth.glb`, `rock_fire.glb`
- [ ] `sky_novice.jpg`, `sky_earth.jpg`, `sky_fire.jpg`

Bodhi plus one island and one sky is enough for a first test on the phone.
