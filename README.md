# Gray Matter — 0.2.0
Minecraft 1.21.1 / NeoForge 21.1.209 / Java 21.

## Controller
- Hold controller and press R (configurable) to open the radial menu; click a sector.
- Single / Reclaim: right-click once.
- Line, Plane, Cuboid, Hollow, Sphere (ellipsoid), Cylinder: hold right-click, aim at second corner, release to build.
- Mouse wheel while dragging adjusts free-air endpoint distance (2–24 blocks).
- Plane uses the shortest drag axis as its normal. Sphere and cylinder fit the drag bounding box.
- Select: right-click drag two corners; purple outline persists when changing tools.
- Delete key or Delete area wheel sector opens confirmation; only nanomaterial is reclaimed.
- Backspace clears selection. Switching away from the held controller cancels unfinished server work.
- Cyan previews show construction, red indicates obstructed cells; large shapes use a bounding box.
- Storage is 100,000 units, or unlimited with creative reservoir in creative mode.
- Each block costs one unit. Reclaim returns paid units only.

Prototype limits: 24 blocks per axis, 4,096 voxels per operation, 32-block server range. One batch per player, eight simultaneous assembly tasks per batch. Occupied/unloaded/denied positions are skipped; no nanites are spent on failed placement. Selection is session-local. Mimicry is not implemented.
No recipes, regeneration, transport, or normal mining drops yet.

## Build
Java 21, Gradle 8.10.2: gradle build
GitHub Actions builds and publishes new versions under Releases. Compilation is not in-game validation.
