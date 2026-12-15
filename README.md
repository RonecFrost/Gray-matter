# Gray Matter — 0.3.4
Minecraft 1.21.1 / NeoForge 21.1.209 / Java 21.

## Controller
- R menu includes a 0–100% assembly speed slider (defaults to 65%). At maximum, up to 64 concurrent blocks per player with 6-tick assembly; global cap 128. Particle budget adapts to load.
- Ctrl+Z cancels unfinished placement and reclaims the last completed build (up to 10 session-local placement operations). Only unchanged recorded nanomaterial is targeted. Refunds depend on reservoir space; deleted structures are not restored.
- Movement toggle: use the independent side button in the R menu or V (configurable). Four rear-mounted, three-segment rectangular legs alternate diagonal stepping pairs and stretch to seek terrain. The controller may be anywhere in the player's inventory while movement is enabled; use swords, pickaxes or other held items normally. R can open the tool menu while carrying the controller; construction still requires it in hand. Space rises, Shift descends, WASD moves via vanilla flight controls. Support range is approximately 12 blocks; losing terrain disables lift. Removing the controller from inventory disables movement.
- Solid nanomaterial and legs share a slowly shimmering silver-sand animated texture (16 frames, 6 ticks per frame with interpolation).
- Hold controller and press R (configurable) to open the radial menu; click a sector.
- Single / Reclaim: right-click once.
- Line, Plane, Cuboid, Hollow, Sphere (ellipsoid), Cylinder: hold right-click, aim at second corner, release to build.
- Mouse wheel while dragging adjusts free-air endpoint distance (2–24 blocks).
- Plane uses the shortest drag axis as its normal. Sphere and cylinder fit the drag bounding box.
- Select: right-click drag two corners; purple outline persists when changing tools.
- Delete key or Delete area wheel sector opens confirmation; only nanomaterial is reclaimed.
- Backspace clears selection. Switching away from the held controller cancels unfinished server work.
- Cyan previews show construction, red indicates obstructed cells; large shapes use a bounding box.
- Storage is 100,000 units, or unlimited with creative reservoir in any game mode.
- Each block costs one unit. Reclaim returns paid units only.

Prototype limits: 24 blocks per axis, 4,096 voxels per operation, 32-block server range. One batch per player, 8–64 simultaneous assembly tasks per batch. Occupied/unloaded/denied positions are skipped; no nanites are spent on failed placement. Selection is session-local. Mimicry is not implemented.
Creative reservoir has no crafting recipe and works in Survival; obtain via Creative inventory or commands. No recipes, regeneration, factory transport, or normal mining drops yet.

## Build
Java 21, Gradle 8.10.2: gradle build
GitHub Actions builds and publishes new versions under Releases. Compilation is not in-game validation.
