## ChangeLogs
## v3.0.0
* Added the VFX Graph, a node graph for particles that run on the GPU, for hundreds of thousands of particles at a time. It needs OpenGL 4.3; everything else in Photon runs as before without it
* Added an editor for VFX graphs: a stack of modules per emitter, a live preview with a scene around it, values shown as they are, particle counts and GPU times, a particle table, advice with buttons that fix what it is about, and a library of built-in effects and templates to start from
* Added modules and nodes for motion, collision, trails and ribbons, events between emitters, lights, sounds, camera shakes and post effects, and for custom code where they do not go far enough
* Added smoke and fire, liquids, sand, snow and jelly to VFX graphs; dynamic lights light the smoke
* Added the world to VFX graphs: particles see blocks, fluids, entities, light and wind, start on creatures and models, follow limbs, and break models into pieces
* Added variables and events of VFX graphs, set and sent by code or by the timeline while the effect plays. Events carry custom parameters
* Added collision with the rigid bodies of MineBox3D for particles, smoke and liquids, if that mod is installed
* Added a library of materials and textures in groups to the editor
* Added baking effects into flipbook textures, with motion vectors, and blending between frames to the texture material
* Added an option to say in the chat what is wrong with an effect, with the line it is about (effect_errors_in_chat, off by default)
* Improved colors brighter than white: they keep their hue instead of turning into white blobs, and the middle of very bright effects goes white. White Heat in the config says how fast
* Improved bloom: wider and smoother, and as wide on large screens as on small ones
* Improved the editors of curves and gradients: numbers, presets, tangents and splitting
* Improved materials: their shaders are built in the background, so an effect stalls the game less the first time it plays
* Improved the order things are drawn in with Iris installed: entities no longer come behind effects they are in front of
* Improved additive particles in fog: they fade instead of taking its color
* Fixed curves in shader graphs ignoring how far their handles reach and their steps; effects that use them can look slightly different
* Fixed FX packs leaving out JSON models, the effects sub emitters play, and the files custom shaders import
* Fixed post effects seeing effects brighter than white cut off, and those that read the depth under shader packs that render smaller than the screen
* Fixed effects reading the depth of an earlier picture once its texture was freed
* Fixed custom shaders missing custom data and mesh colors in some draws
* Fixed gradients with two keys at the same time turning black
* Fixed models without faces running NVIDIA drivers out of memory
* Fixed the ambient light under dynamic lights being that of an earlier time of day after a pause
* Fixed the last closed FX scene staying in memory
* Fixed new objects of an FX taking two steps to undo
* Removed a few protected members of editor widgets; mods that only play effects need no change
* Photon is now licensed under the LGPL v3
* Bump up ldlib2 to 2.2.54.a and kilagraph to 21.1.0.22
## v2.2.15
* Improved effects under Iris shader packs: they now go over the finished frame with Photon's own bloom in every pack. In BSL, Complementary, Solas, Photon (the pack) and similar ones their colors are no longer washed out, and distortion and scene color read the lit picture; the pack's fog and rain no longer cover them there
* Added an option to put FX inside the shader pack's picture (fx_in_shader_pack, off by default): they go in before the pack's bloom, exposure and tone curve and keep their colors, at the cost of some CPU time every frame
* Added PackScene, letting other mods lay what they draw into a shader pack's picture, or over its finished frame, in order with Photon's effects
* Improved effect loading, so an effect stalls the game less the first time it plays: shared shaders load with the loading screen, effects preload one object at a time, models are parsed in the background and obj files parse faster
* Improved custom shader materials: those with the same shader share its compiled programs instead of compiling one each
* Fixed occlusion and soft particles being off in shader packs that render at a lower resolution, such as Kappa
* Fixed particles at negative coordinates taking the light of the neighbouring block
* Fixed effects showing twice when a mod renders the level a second time in a frame
* Fixed variables not being draggable from the blackboard into shader graphs and post effect graphs; one dropped onto a port of its type is now connected to it
* Bump up ldlib2 to 2.2.53 and kilagraph to 21.1.0.21.a

## v2.2.14
* Added Frame and Fixed Rate sampling to trails and ara trails: they also record the path between ticks, so a fast swing keeps its arc instead of turning into straight segments, at the exact poses an animation system such as EntityStudio reports
* Added a Camera Relative Position GPU data channel, exact at any distance from the world origin
* Improved precision far from the world origin: each effect keeps an origin of its own, so particles, trails, ara trails, beams, sorting, KilaMaterial box projections and world UVs, shader graphs and post effects no longer jitter or drift there
* Fixed ara trails with View alignment flipping and tearing at the head between ticks, textures jittering as the tail shrinks, and color over segment time flickering at the head
* Fixed constant vertex colors sometimes coming out one step darker after ara trail smoothing or a gradient, which made shaders that read the color as data flicker
* Bump up ldlib2 to 2.2.52 and kilagraph to 21.1.0.20

## v2.2.13
* Added a texture library: import PNG files and drag them onto any texture slot
* Added Max Length and Length Fade to trails and ara trails
* Fixed trail and ara trail ribbons folding over in tight turns; the texture now stays centred on the path there, and Squash Texture In Turns keeps the old look
* Fixed ara trail heads swinging round when the emitter stops suddenly, flickering when the head reaches the last point, and lagging a tick behind fast-turning blades with Local alignment
* Fixed effects vanishing after Iris rebuilt its pipeline (the R key, or turning shaders off and on)
* Fixed several v2.2.12 issues: looping sub-emitter copies not winding down with their host, the game stalling when a smoothed trail's head jumped far within one tick, negative prewarm, and camera anchors losing their camera after an editor seek

## v2.2.12
* Added Unity-style emitter settings: prewarm, start delay, simulation speed, play on awake, stop actions, a fixed or automatic random seed, Loop Until Replaced, emission over distance, a gravity modifier, scaling modes and the emitter velocity source
* Added Unity-style motion: Acceleration and Velocity force modes, randomized forces, Speed and Angle modes for rotation over lifetime and by speed, curl noise, and a noise module matching Unity's strength, units, remap, quality, octaves, damping and scroll
* Added triggers and capsule colliders
* Added Unity-style shapes: align to direction, randomized and spherized directions, randomized positions, texture masks that clip or tint spawns, cone volumes, and mesh spawn modes with normals, vertex colors and single submeshes
* Added hierarchy sub-emitters: an FX object of the same effect can be a sub-emitter, with follow parent, align to velocity, a shared particle cap and inherit modes
* Added ribbon trails, local-space trails and a per-vertex trail lifetime mode
* Added Unity-style particle rendering: facing modes, pivots, Max Particle Size, camera velocity scale and freeform stretching for stretched billboards, sorting layers and sort modes, and Sorting Group and Camera Anchor objects
* Added a UV Animation module (like Unity's Texture Sheet Animation): grids or sprites, whole sheet or single rows, lifetime, speed or FPS timing, extra UV sets and frame blending, with matching UV Animation and Mesh Attributes shader graph nodes
* Added gradient modes (Blend, Fixed, Perceptual Blend), random colors from a gradient, HDR start, over-lifetime and by-speed colors, curve pre/post wrap (Clamp, Loop, PingPong) and Unity's random-between-two-curves blending
* Added independent per-channel randoms to custom data
* Added Unpack and Unpack Completely to FX instances (like Unity prefabs): turn an instance into ordinary objects and merge its timeline into the effect, warning first when the result would not play exactly the same
* Added stencil portals: an emitter's own shape opens a window, visible or hidden, and other emitters draw only inside or only outside it; works with shader packs
* Added parallax occlusion to KilaMaterial
* Added up to three distortion textures to KilaMaterial, each with its own weight, and a distortion fade texture
* Added particle links to KilaMaterial: its colors can follow the particle color or a custom data stream, and 24 of its values can be driven by particle data
* Added emitter and particle orientations and an orthographic mode to KilaMaterial projection, more screen distortion options and stacked color fringes
* Added an sRGB option to KilaMaterial scalar texture slots
* Added a focus distance and a lens falloff to depth of field
* Improved curve and gradient popups: they can be dragged and resized, and remember their size
* Improved particle performance and memory use (ticks, render preparation, trail projection, curve sampling, noise and per-particle randoms)
* Fixed a child object switching on for one tick when its parent's control clip restarted it
* Fixed transform gizmo undo history in the scene view
* Fixed missing translations for enum options, registry names and field labels in the editor
* Fixed the curve editor background ignoring the editor theme
* Fixed several particle bugs: force acceleration, radial and orbital velocity, inherit velocity, noise rotation and size, burst spread on arcs, custom data padding and trails lagging a tick behind their particles; effects saved by earlier versions keep their behaviour
* Bump up ldlib2 to 2.2.49 and kilagraph to 21.1.0.18

## v2.2.11.a
* Fixed a crash on startup when the game window was resized while mods were still loading

## v2.2.11
* Added timeline sections (like Unreal montage sections): split a timeline into named sections that play once, repeat or loop until told to move on, so one effect can hold a start, a loop of any length and an end; edit and preview them in the timeline editor, and switch them from Java (FXRuntime.sections()) or with /photon fx section
* Added release sections: stopping an effect without force (such as destroy(false) or /photon fx remove ... false) plays its release section first, then lets it wind down
* Added a Drain exit mode to control clips: when the clip ends, its object stops emitting and the particles fade out instead of vanishing
* Added Loop and PingPong lifetime modes to particles, which keep cycling through their lifetime and only die once their emitter is stopped
* Fixed effects stopped without force misbehaving while they faded out: their timeline kept running and brought objects back, particles with a Start Lifetime of 0 never died, and lights went out early
* Fixed timeline animations stuttering when an effect plays at a rate other than 1
* Fixed /photon fx remove entity skipping the remaining targets after one that had no effects

## v2.2.10
* Allowed creating a ParticleEmitter directly from a ParticleConfig
* Fixed scene color and depth sampling in an editor popped out into its own window
* Fixed glTF models not reloading after their file is edited in the assets folder
* Fixed billboards not spinning when Rotation over Lifetime uses world or custom space
* Fixed the FXPack manager overflowing with many effects; it is now a resizable, scrollable window
* Fixed pasting onto a curve field reverting
* Fixed the FX instance Revert option missing when right-clicking inside an override row
* Fixed missing translations and some editor labels

## v2.2.9
* Added FX instances (like Unity prefabs): place an .fx inside another effect, at any depth, and override, disable or delete what it places; only the overrides are saved, so it keeps following its source
* Added a new particle collision system with colliders, triggers, entities and fluids; collision is swept, so fast particles no longer pass through walls
* Added preloading effects ahead of their first play (FXHelper.preload), warming their shaders, textures and sub-emitter effects in the background
* Added converting an .fx into an editable project, from the File menu or the FXPack manager, and removing effects from an FXPack
* Fixed FXPack updates not taking effect until a resource reload
* Fixed stacked screen distortion falling back under after-pack shader packs
* Bump up ldlib2 to 2.2.43

## v2.2.8
* Added dynamic lights: clustered point and spot lights with voxel soft shadows, a Light object, particle light emission and lit particles
* Added volumetric lights and fog volumes
* Added dynamic lights to shader graphs (Dynamic Light node) and custom shaders
* Added KilaMaterial, a built-in all-in-one VFX material, with 27 presets grouped by category
* Added exporting a KilaMaterial as a shader graph, and an optional render state on shader graph materials
* Added a custom space to force, velocity, rotation and ara trail gravity
* Added copy, paste and duplicate for FX objects
* Fixed ara trail physics stutter
* Fixed speed and loop being ignored by per-particle animation phase
* Fixed removed FX objects' children staying in the project and coming back after reopening
* Fixed hierarchy shortcuts doing nothing right after a context menu action
* Fixed integer literals in float math breaking particle and bloom shaders on GLSL ES translators (mobile launchers)

## v2.2.7
* Added animated glTF models: rigged glb import, animation picker, per-particle animation phase and optional frame blend
* Added dynamic mesh injection, so other mods can feed geometry that changes while it is drawn
* Added optional soft particles to the texture and sprite materials
* Added mesh facing modes to the Model render mode, matching Unity's RenderAlignment
* Added editor keyboard shortcuts for the gizmo, scene view toggles and timeline transport
* Added a playback rate to FXRuntime, scaling the objects and the timeline clock together
* Improved the timeline transport with icon buttons, step and jump-to-end controls
* Fixed GPU instancing aborting the process on a GL 3.2 context
* Fixed a missing material drawing models untransformed under GPU instancing
* Fixed model particles ignoring their parent's rotation and using XYZ euler order instead of Unity's ZXY
* Fixed shader graph texture parameters dropping the wrap and filter picked on them
* Fixed timeline ruler labels being clipped at the edges
* Fixed incorrect first frame data while delayed
* Bump up ldlib2 and kilagraph

## v2.2.6.a
* bump up ldlib version
* Fixed gltf loader

## v2.2.6
* Fixed object space on the Transform and View Direction nodes

## v2.2.5
* Fixed creating curves, materials and gradients from the asset browser
* Added FXSceneOptions
* Added vertex tangent support
* Added glTF models

## v2.2.4s
* Cached the FX listing and dropped it on resource reload
* Fixed a failed shader compile being retried every frame
* Added project icon
* Fixed sun bloom

## v2.2.3
* Added HDR supports
* Added more shader nodes

## v2.2.2
* Fixed cloud rendering
* Added more iris compact
* Added node descriptions

## v2.2.1
* Fixed cloud rendering issue
* Fixed blit blend while bloom off
* Fixed gradient drop deep copy
* Fixed VelocityOverLifetime space and cleanup
* Added simulation space for VelocityOverLifetime
* Improved sub emitter searching
* Added AudioClip volume pitch curve support
* Fixed opaque bloom behavior

## v2.2.0
A major release that grows Photon from a particle editor into a full real-time VFX toolkit:
a Unity-style Timeline, node-based Shader Graph and Post-Processing editors, a formal
simulation-space and force-field model, mesh/model particles, a GPU-instanced render pipeline,
and a way to package and ship finished effects.

### Timeline
A non-linear timeline for animating effects over time.
- **Animation tracks** — keyframe almost any emitter/module property with curve, gradient, and
  expression clips; keyframes, tangent handles, and color stops are directly editable.
- **Record mode** — play the effect and capture live edits as keyframes.
- **Signal, Seed, and Audio tracks** — fire events, re-roll randomization, and drive sound; tracks
  can be grouped.
- **Post-Process track** — schedule post-processing effects as clips.
- Multi-select, edge snapping, no-overlap placement, and smooth scrubbing.

### Shader Graph
Author particle / trail / beam materials as node graphs instead of writing GLSL.
- Full node palette: scene color/depth, geometry (position/normal/view) across object/world/view
  space, camera, UVs, math, and texture nodes.
- Curve / gradient / sampler value types with inline editors, plus reusable function subgraphs.

### Post-Processing
An Effect Graph chains fullscreen passes, each pass its own Fullscreen Shader Graph.
- A library of built-in effects: bloom, depth of field, blurs, vignette, chromatic aberration,
  glitch, film grain, outline, color grading, and more.
- Requested as timeline clips with animatable weight and per-parameter overrides; overlapping
  requests blend by weight.
- **Custom Mask / Custom Depth** — per-object masking (Unreal CustomDepth/Stencil style): flag
  emitters into named groups, then cull or outline effects to just those pixels.
- **Custom texture inputs** — feed external images (LUTs, noise, ramps) into effects, baked into
  the graph or exposed as a clip-settable sampler parameter.
- Hand-written core-shader passes work alongside graph passes.

### Simulation & Forces
- **Simulation space** — Local / World / Custom; particles are stored in their simulation space,
  so moving or rotating the whole effect behaves correctly.
- **Force Field object** — mirrors Unity's ParticleSystemForceField core set (directional,
  gravity, drag, vortex).
- **External Forces module** — emitters respond to force fields in the scene.

### Models & Meshes
- Particles can render as 3D meshes; a universal mesh input backs both the Shape module and a
  Model render mode.
- OBJ and JSON model sources, plus built-in primitives. yeah, you don't need to use a JSON file to load objs anymore.

### Custom GPU Data
- Per-emitter custom data streams (vector/color functions) readable per particle in shader graphs
  and hand-written shaders, on tile / trail / beam / ara-trail, with selectable time sources.

### Rendering
- Rebuilt into dedicated renderer classes with **GPU instancing** for tile, trail, and beam
  particles (toggleable per emitter).
- **Per-instance render overrides** — override an emitter's material/renderer at runtime and from
  the timeline, with no data copies.
- Smoother AraTrail tails with UV fixes; flat and tube trail rendering.

### Distribution
- **FX Packs** — export an effect and everything it references (materials, graphs, meshes,
  textures, shaders) into a single `.fxpack` (a standard resource-pack zip). Shared resources are
  content-addressed and deduplicated, and packed textures stay reskinnable.

### Quality of Life
- Reworked timeline UI, curve-editor improvements and rendering fixes, clearer FX hierarchy
  interaction, new icons, better number-function configuration, and clip right-click menus / paste.

### Performance
- Parallel particle updates with a safe light-cache handshake and small-queue threshold, emitter
  update micro-optimizations, and coalesced scrubbing with fast-seek replay.

### Stability
- Fixes for sub-emitter thread-safety and gating, looping bursts, bounce, lifecycle, NaN guards,
  GPU light ordering, UV sheet wrapping, and rotation-axis parity.

# v2.1.5
* Added billboard facing, render mode None, and shape arc controls (Thanks for the PR #50, @Shane77)
* Added auto load models under the photon models
* Improved zh_cn lang (Thanks for the PR #48, @Moflop)
* Added billboard stretch (Thanks for the PR #48, @Moflop)
* Bump up ldlib2

# v2.1.4
* bump up ldlib2 and remove deprecated APIs
* added command to covert photon1 fx into photon2 fx format (thanks @Cdogsnappy)
    * `/photon_client convert`, which will grab all `.fx` files from the directory in `ldlib2/assets/photon/fx_old` and convert them to their photon 2 equivalent, placing the result in the neighboring /fx directory.

# v2.1.3.a
* Added animation tiles compat for previous versions
* Added ViewPort uniform

# v2.1.3
* Bump up ldlib to v2.1.7, better editor performance, and qol.
* Added collided friction
* Added random value for additional gpu data

# v2.1.2
* Bump up ldlib to v2.1.4, better shader support

# v2.1.1
* Bump up LDLib2 version to 2.1.3+
* Fix the timer exception of BeamEmitter and any bugs of AraTrail. (Thanks @dfdyz)
* Added `colorOverSegmentTime` and `thicknessOverSegmentTime` for AraTrail. (Thanks @dfdyz)

# v2.1.0
* Bump up LDLib2 version to 2.1.0+
* Fixed UV Animation tiles definition and behavior
* Fixed GPU Instance rendering error while having multiple particles greater than max particle number
* Added zh_cn localization (Thanks @Arcomit)
* Added lang for config (Thanks @hi4444)
* Added Raycast mode for beam particles (Thanks @OmbreMoon)

# v2.0.6
* bump up ldlib2 to fix ResourcePack loading

# v2.0.5
* add mesh sorter for all vertex format
* merge materials to reduce useless drawcall
* better initial config value

# v2.0.4
* Added AraTrail
* Added SpriteMaterial
* Added wireframe mode
* Added multiple materials rendering supports
* Added DataFixer for LTS
* Added Particle Emitter prewarm
* Added Particle Radial Velocity
* Added Animation Tool Panel

# v2.0.3.b
* Fixed Try to access MeshData during reloading

# v2.0.3.a
* Fixed Random Color crash
* Fixed Gradient Resource drag drop

# v2.0.3
* Fixed crash
* Fixed delay doesn't work
* Fixed invalid immediately buffer after using GPU Instance
* Fixed Function Shape with zero speed
* Bump up ldlib2

# v2.0.2
* Fixed uv animation settings crash
* Added more lang entries for configs

# v2.0.1
* Cache draw target depth texture
* Fixed Registries loading
* Added Game Time Control
* Fixed resource releasing
* Check LDLib2 version