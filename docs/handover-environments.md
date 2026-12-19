# Handover: Bodhi's 3D environments (Zen Mode: Focus Lock)

This hands over the 3D *environment* work: the floating islands Bodhi kneels on. Use it to help design and generate the islands for the remaining ranks, and to write the generation prompts.

## 1. The app in one paragraph

Zen Mode: Focus Lock is an Android app (Kotlin, Jetpack Compose) that locks the phone for a focus session. A daily-streak ladder gives ranks, and each rank has a mascot, **Bodhi**, a chibi child monk: shaved head, white tilak with a red dot, closed eyes, gentle smile, rudraksha beads, saffron-orange robe over a white under-cloth. Tapping Bodhi's badge opens a 3D scene: Bodhi on a small floating island, over a dark, blurred view of the app.

## 2. Rank ladder (one island per rank)

| Days | Rank | Element | Glow | Motto | Island |
|---|---|---|---|---|---|
| 0 | Novice Monk | Spirit | none | Every journey starts with one quiet breath. | **Done** (see section 3) |
| 1 | Earth Initiate | Earth | soft | The ground wakes beneath you. | Needed (uses Novice for now) |
| 3 | Earth Guardian | Earth | silver | Unmoved by distraction. | Needed |
| 7 | Earth Ascendant | Earth | gold | The mountain answers to you. | Needed |
| 10 | Inner Flame | Fire | silver | A quiet fire that does not go out. | Needed |
| 14 | Blazing Spirit | Fire | gold | Your focus burns bright. | Needed |
| 21 | Soul of Agni | Fire | radiant | Three weeks. The fire is yours to command. | Needed |

Water, Air and Spirit ranks come later. Islands should **escalate** within an element: each rank's island grander, more magical and more glowing than the last, matching the Glow column.

## 3. What exists: the Novice island

- **Look:** a round chunk of floating earth. A grassy top with small wildflowers and pebbles, a flat **stone circle** at the front where Bodhi kneels, and a **pink cherry blossom tree** at the back left. Underneath: rocky brown cliff blocks with moss and hanging roots, tapering to a point. Stylised and soft, like a mobile game asset or a Pixar-style diorama. Not photoreal.
- **How it was made:**
  - Concept art was made in Gemini (a square image of the island alone, on a plain background).
  - It was turned into 3D with **Meshy** (Pro plan, image-to-3D), then remeshed to about 30K triangles.
  - A script cut the tree out as its own node, `tree_pivot`, with the pivot at the base of the trunk, so the app can shake it.
- **Size in the app:** the island glb is about 1.9 units wide as Meshy exports it, and the app scales it by 0.5. File size is 2.7 MB with textures shrunk.
- **Interactions** (all done in app code, not in the model):
  - The scene rises in, then bobs gently.
  - Drag to orbit and pinch to zoom; zoom is limited so the camera can't pass through the island.
  - Tap the tree: it shakes, 16–20 blossom petals fall onto the grass, rest, then fade.
  - Tap Bodhi: he plays one of three reactions on his own skeleton (shrug, hand on heart, nod), then goes back to praying.

## 4. Bodhi (fixed: don't redesign him)

- He is one rigged model, made in Meshy and rigged in Mixamo. He loops **"Kneeling In Prayer"** (palms together).
- He is placed on the island at a measured seat point and turned 20° towards the camera.
- **Hard rule from the product owner:** never swap Bodhi's model for another one (for example a separate standing model). It looks terrible. All motion must play on his single skeleton.
- He kneels about 0.29 units tall on an island about 0.95 units wide, so each island needs a **flat, open spot near the front centre** sized for a kneeling child.

## 5. Requirements for each new island

**Composition**
- One floating island, seen from slightly above and in front, on a plain background (for clean image-to-3D).
- A clear, flat, open "seat" area front-centre for Bodhi: a stone circle, flat rock, lotus platform, ember-lit altar or similar. Keep tall objects out of the front half, so they never hide him.
- One "hero" interactive element at the back or side, like the cherry tree: shrine bells, a crystal, a fire bowl, a waterfall source and so on. It must be a **separate, distinct object** (not merged into rocks), so a script can cut it out as its own node to animate when tapped.
- Small enough to read on a phone at a glance. Rich in silhouette, not cluttered.

**Style**
- Must match the Novice island: stylised, soft, rounded shapes, saturated but gentle colours, hand-painted textures, matte (not glossy).
- No text, logos, people, animals or other characters (Bodhi is added separately).

**Technical**
- Image-to-3D in Meshy (Pro; outputs use the private licence), exported as GLB with PBR textures.
- Target 25–35K triangles after remesh. One 1024 px base-colour texture is enough after shrinking. Keep each island at or under about 3 MB in the app.
- Y up, with the island's base roughly centred under the origin.
- **Don't** use Meshy's "Motion Prime" (its outputs are restricted in the EU, UK and South Korea). The app ships worldwide.
- Budget: about 35 Meshy credits per island including retries.

**Element themes** (starting points to refine):
- **Earth Initiate:** the Novice island, waking up. Greener, sprouting saplings, a small stone lantern, soft glowing moss. Hero: a young banyan or bodhi sapling.
- **Earth Guardian:** sturdier. Standing stones, a small carved stone shrine, terraced rocks, silver-grey accents and silver-leaf trees. Hero: a hanging temple bell.
- **Earth Ascendant:** a mountain peak island. Tiny pagoda or stupa, golden-leaf tree, gold veins in the rock, clouds hugging the base. Hero: a golden prayer-flag line or a bell.
- **Inner Flame:** warm dusk palette. A brass diya and oil lamps around the seat, ember-red leaves, warm glow. Hero: a large standing lamp (deepam).
- **Blazing Spirit:** volcanic-but-calm. Dark basalt with glowing amber cracks, a fire bowl, flame-shaped flowers, gold trim. Hero: a sacred fire bowl.
- **Soul of Agni:** the most radiant. Floating rings of fire, a golden fire altar (yajna kund), lava falls dripping off the edge as light, sparks. Hero: the altar flame.

## 6. What to hand back

For each island:
1. **The image prompt** for the concept art (Gemini or any image model): square, island alone, plain light background, 3/4 view from slightly above.
2. **A short Meshy note:** any image-to-3D settings worth changing, and what to check before accepting (seat area flat, hero object separate, no holes, no floating bits).
3. **The hero interaction idea:** what tapping it does, in one or two sentences. Keep it subtle and calming; animations run in app code (shake, glow pulse, particles falling and fading).

## 7. How a finished island goes into the app (for context)

Scripts live in `tools/bodhi3d/` in the repo:
- `split_tree.py` cuts the hero object into its own node with a pivot at its base.
- `shrink_glb.py` shrinks textures and drops unused data.
- `make_meshy_scene.py` assembles the app's asset folder.

In `MeditateActivity.kt`, each island needs a few measured points:
- `SEAT`: where Bodhi kneels.
- `CANOPY`, `TREE_BASE`: the hero object's tap target and pivot.
- `GROUND_Y`: where falling particles land.
- `ISLAND_SCALE`: the island's scale.

Today every rank uses the Novice island. Switching per rank is a small code change once the islands exist.

## 8. Lessons learned

- The **original Gemini artwork** gave far better 3D than generating the island from a text prompt. Start every island from a strong, clean concept image.
- Thin details (petals, leaves, flames) remesh into blobs. Favour chunky, readable shapes: clustered blossoms, solid flame shapes.
- Make the hero object clearly separated from the ground in the image. It makes the cut-out clean.
- Glossy materials look like plastic in the app. Ask for matte, painted surfaces.
- Bodhi's chibi proportions (big head, short arms) rule out props he'd have to hold or reach.
