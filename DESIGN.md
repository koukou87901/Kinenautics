# Kinenautics design: free-routed ropes

Goal: ropes that run through any number of waypoints (pulleys, guides), slide through them, can close into a loop,
and drive or are driven by Create rotation. Built as our own rope system on top of Sable's native rope physics,
not by patching Simulated's one-rope-per-block strands.

## Why our own system

Simulated's rope (`ServerRopeStrand`) is owned by one `RopeStrandHolderBehavior`, which stores one rope id.
Every lookup goes through "block position + behaviour type", so a block can't hold two ropes, and the native
rope (Sable `RapierRopeHandle`) can only be pinned at its two ends. Mid-rope pins and forces don't exist.

## Model

- **Rope**: id, list of **nodes**, closed flag, total rest length, rope type.
- **Node**: a block that the rope is attached to or runs through: block pos (plot coordinates on a sub-level),
  sub-level id or none, kind (`ANCHOR` = fixed end, `GUIDE` = passes freely, `PULLEY` = passes and is coupled to rotation).
- **Span**: the rope piece between node i and node i+1 (and last -> first when closed). Each span is one Sable
  `RopePhysicsObject` (subclass `KineticRopeSpan`), START attached at node i, END at node i+1.

Sliding: Sable lets us change the length only at a span's START. Every span starts at its upstream node, so moving
length `d` through node i means: span i (starting at node i) grows by `d` at its start, span i-1 shrinks by `d`
at its start (node i-1). Total length stays constant; the solver moves the rope along the span.
For a closed loop the same rule applies cyclically, so the rope can circulate like a belt.

Which way it slides, per node and tick:
- `GUIDE`: from tension. Tension per span ~ stretch = current length / rest length. Length moves from the
  slack side to the taut side, damped (friction setting).
- `PULLEY`: driven by the shaft when the kinetic network turns it (speed -> length per tick), otherwise free like a
  guide and its slide speed becomes the generated rotation (later phase; RPM quantised to keep networks calm).

## Server

- `KineticRopeManager` per level (SavedData): ropes by id, node index by block pos.
- Hooks: `SableEventPlatform.onPhysicsTick` (length transfer, attachment refresh), `onSubLevelContainerReady`
  (register a `SubLevelTrackingPlugin` for syncing), block removal (drop the rope or shorten it), sub-level moves via
  `BlockSubLevelAssemblyListener.afterMove` on our blocks (re-point nodes; also covers splits).
- Spans are added to `SubLevelPhysicsSystem` only while both ends are loaded (ticket manager check, like Simulated).

## Client

- Own payloads: rope created/removed (nodes), span points snapshot (interpolation tick), stopped.
- `ClientKineticRopes`: snapshot buffer + interpolation per span (same idea as Simulated: about 6 ticks of buffer).
- Renderer: level render stage, draws each span with Simulated's rope partial models so both rope kinds look the same;
  pulley wheels animate from the slide speed. The ground fix (push points out of blocks) is shared.

## Placement

Uses Simulated's rope item (rope coupling), extended by a mixin. When the first click is on a Kinenautics node block
(anchor, guide, pulley), the item switches to route mode: click each waypoint in order, then the last node.
Clicking the first node again closes the loop (phase 2). Sneak + click undoes the last waypoint (Simulated's
sneak-click clear is kept when no route is in progress). A preview line shows the route and the length.
Clicks that start on Simulated's own connectors or winches keep Simulated's behaviour unchanged.
Route mode stores its waypoints in our own data component on the stack.

Rope ends are Kinenautics blocks only (decided 2026-11-26). Closed loops come with the pulley in phase 2.

## Phases

1. Rope data, spans, save/load, sync, rendering, placement with the extended rope item, ANCHOR and GUIDE blocks
   (sliding by tension).
2. PULLEY block: kinetic drive (shaft -> rope travel), closed loops.
3. Rope -> rotation (generator), pulley as bearing (rotates the attached sub-level).
4. Optimisation: sleep spans that stop moving, cheaper sync (delta + quantised), fewer span objects for straight runs.
5. Optional: Simulated interop (end a rope on a Simulated rope connector or winch).

## Open risks

- Tension from stretch only; feel needs tuning in game.
- Many spans per rope cost physics time; phase 4 handles this.
- Sub-level splits: rely on `afterMove`, verify with the split test used for Simulated ropes.
