# Gray Matter — 0.4.2
Minecraft 1.21.1 / NeoForge 21.1.209 / Java 21.

## Controller
- R menu includes a 0–100% assembly speed slider (defaults to 65%). At maximum, up to 64 concurrent blocks per player with 6-tick assembly; global cap 128. Particle budget adapts to load.
- Ctrl+Z cancels unfinished placement and reclaims the last completed build (up to 10 session-local placement operations). Only unchanged recorded nanomaterial is targeted. Refunds depend on reservoir space; deleted structures are not restored.
- Movement app: open Movement from tablet home; toggle legs using the persistent header switch on any app or V in gameplay. Independent of the selected construction tool. Four rear-mounted three-segment legs attach to exposed collision-shape corners. WASD plus Space/Shift send movement intent; legs aim two blocks ahead, then try behind, left, right and overhead. Alternating diagonal pairs retain world-space contacts; unsupported legs retract. A planted floor, wall or ceiling anchor within about 12 blocks provides lift through vanilla flight controls (player remains upright). The controller can be anywhere in inventory; removal or loss of nanites disables movement. R opens tools while carrying; construction requires holding it.
- Solid nanomaterial and legs share a slowly shimmering silver-sand animated texture (16 frames, 6 ticks per frame with interpolation).
- R reopens the last tablet application in the current session; Home returns to the launcher; Build contains shape tools, speed slider, Areas and Select. Hold tablet to use tools.
- Single / Reclaim: right-click once.
- Line, Plane, Cuboid, Hollow, Sphere (ellipsoid), Cylinder: hold right-click, aim at second corner, release to build.
- Mouse wheel while dragging adjusts free-air endpoint distance (2–24 blocks).
- Plane uses the shortest drag axis as its normal. Sphere and cylinder fit the drag bounding box.
- Areas: right-click drag two corners to save named region markers. Up to 128 markers per player/world/dimension, stored locally on the client and retained across sessions. Select: click an area or block to open contextual actions. Sneak-click bypasses area markers. Areas app lists saved regions. Selected outline gold; other markers purple. Drag HUD, saved area list and selection actions display inclusive X x Y x Z dimensions and total block count. Backspace deselects without deleting. Delete while in Select removes only the marker after confirmation. Reclaim and Mine are explicit actions; mining uses vanilla loot and skips containers, nanomaterial, unbreakable blocks. Mimic appearance opens a searchable, paged creative-style block palette; choose a model and Apply. Build app Mimic is a reusable single-block brush; Mimic palette changes its material and initial 0/90/180/270-degree horizontal orientation. Rotate tool turns existing mimics 90 degrees per right-click (Shift reverses); Unmimic restores silver without reclaiming. Area reset remains available. Default baked-model blocks (including stairs, slabs, flower pots, glass) are supported. Special entity-only models, fluids, and air are excluded. Non-full shapes dissolve into silver grains and reform, then all models use a diagonal white sweep to reveal their texture. Collision and outline follow the chosen shape; functional properties are not copied. Reset restores silver. Switching away from held tablet cancels unfinished server work.
- Cyan previews show construction, red indicates obstructed cells; large shapes use a bounding box.
- Storage is 100,000 units, or unlimited with creative reservoir in any game mode.
- Each block costs one unit. Reclaim returns paid units only.

Prototype limits: 24 blocks per axis, 4,096 voxels per operation, 32-block server range. One batch per player, 8–64 simultaneous assembly tasks per batch. Occupied/unloaded/denied positions are skipped; no nanites are spent on failed placement. Area markers are local to the client; server validates operation positions. Mimicry is prototype visual and shape-only (block entity rendering; default state, no special entity renderer).
Creative reservoir has no crafting recipe and works in Survival; obtain via Creative inventory or commands. No recipes, regeneration, factory transport yet.

## Build
Java 21, Gradle 8.10.2: gradle build
GitHub Actions builds and publishes new versions under Releases. Compilation is not in-game validation.
