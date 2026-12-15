# Gray Matter — 0.1.0 prototype
Minecraft 1.21.1 / NeoForge 21.1.209 / Java 21.

## Test
Open the Gray Matter creative tab. Take the controller and a storage item.
The finite reservoir starts at 100,000 units; creative storage is unlimited in creative mode.
Hold a reservoir for the HUD and right-click for a quick readout.
Hold the controller for a cyan placement hologram; right-click a face to assemble one block.
Sneak + right-click to toggle reclaim mode (amber). Right-click nanomaterial to recover paid material.
One full block costs one unit. Creative-supplied blocks cannot create finite nanites.
No recipes, normal mining drops, transport, area building, regeneration, or mimicry in this prototype.

Assembly uses a server-side 20 tick queue, rechecks occupancy and inventory before charging, and sends visual-only directed particle waves. A custom shaded cube sprite follows a curved path and settles onto a 3D lattice.
The preview is a translucent target volume, not a schematic importer.
The prototype uses standard placement/break hooks; claim-mod compatibility has not been tested.

## Build
Use Java 21 and Gradle 8.10.2: gradle build
GitHub Actions uploads the compiled jar on pushes to main when the build passes.
