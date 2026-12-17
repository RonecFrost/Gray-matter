# Survival machine foundation

This development branch retains v0.6.7 recipes and NeoForge/Minecraft versions. It is deliberately not a release.

## Working machine interfaces

- Coal burner: 64,000 FE internal buffer, coal/charcoal in slot 1, controller charging in slot 2. Existing generation is 20 FE/tick, a fuel item burns for 1,600 generating ticks, charging transfers up to 80 FE/tick, and adjacent FE output remains up to 80 FE/tick.
- Controller: 32,000 FE charge, one FE per tick while held and one FE per second while carried (creative controller exempt). Normal controllers start empty. Powered controller is required for tools. Creative controllers remain unlimited.
- Rack: four module slots, processor or memory; occupied slots are visible in the physical front of the rack. Per-module energy cost is provisionally 2 FE/tick. Displays provisional capacity of 1,000 compute units/sec per powered processor and 1,024 memory units per memory module. Transfer is zero because there is no research/data transport yet.
- Fabricator: 64,000 FE, 32,768 tin units, an internal mixed-material vat of 4,096 units and up to eight distinct material types. Direct coal, charcoal and silicon input; tin ingot input; portable material tank deposit and withdrawal; reservoir output. A withdrawal tank stays single-material; a nonempty output tank requests its own material type. Hover the vat to see exact quantities. Only coal or charcoal currently fuels the existing nanite fabrication recipe (40 FE/tick, 100 ticks, one carbon unit and 128 tin units make 128 nanites). Silicon is stored for future recipes.
- Nano port: deposit and withdrawal slots for portable tanks, plus solid material deposit. Still requires at least one face-adjacent universal tank. The old held-item shortcuts and shift-empty-hand extraction remain. No new external-tank material format is introduced.
- Core: a persisted custom network name, signal discovery in loaded chunks within 64 blocks, explicit connect/disconnect from the tablet Networks page. Previously existing core linking by direct interaction remains. No research or autonomous control is implemented by a link alone.

Legacy machine inventory contents are redistributed to appropriate slots. Any surplus is preserved in a recovery inventory accessible by sneaking and interacting empty-handed. Breaking the machine drops recoverable inventory.

## Next milestone: persistent network jobs

The core, rather than the tablet or the player, should possess the jobs. Store them in core persistent data, and show status/control on a connected tablet. Networks should only act on loaded chunks and resources within their signal scope. Add access control before exposing jobs on public servers.

### Maintain blueprint

Select an existing area or placed blueprint. The core stores a snapshot of target block states, including mimicked nanomaterial state where relevant. Compare a bounded number of positions each tick. Missing blocks are reconstructed using nearby available resources, nanites and power. Conflicting blocks should be reported, with destructive repair an explicit opt-in. Do not copy block-entity inventories or duplicate items. Pause safely when resources, signal or chunk availability fail.

### Transport lines

Select a source and destination inventory in-world, specify an exact item filter and transfer amount, and create a named persistent line. Support both fixed batch size and maintaining an exact destination stock target, optionally with a minimum source reserve. Verify both inventories and capacity before withdrawing items, charge nanites for each successful trip, and conserve contents if a transfer cannot finish. Pause/resume/delete individual jobs. The core operates while the player is away, but does not force chunks to load. Reuse the established swarm effects for actual transport after transactional handling is verified.

Research, higher-tier processing, material disassembly/purification, wafer fabrication, and alternate transport machinery remain separate milestones.
