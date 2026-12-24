# Changelog
## v26.1.2.14
* Added Frame and Fixed Rate sampling to trails and ara trails: they also record the path between ticks, so a fast swing keeps its arc instead of turning into straight segments, at the exact poses an animation system such as EntityStudio reports
* Added a Camera Relative Position GPU data channel, exact at any distance from the world origin
* Improved precision far from the world origin: each effect keeps an origin of its own, so particles, trails, ara trails, beams, sorting, KilaMaterial box projections and world UVs, shader graphs and post effects no longer jitter or drift there
* Fixed particles at negative coordinates taking their light from the neighbouring block
* Fixed ara trails with View alignment flipping and tearing at the head between ticks, textures jittering as the tail shrinks, and color over segment time flickering at the head
* Fixed constant vertex colors sometimes coming out one step darker after ara trail smoothing or a gradient, which made shaders that read the color as data flicker
* Bump up ldlib2 to 26.1.2.52 and kilagraph to 26.1.0.20

## v26.1.2.13
* Added a texture library: import PNG files and drag them onto any texture slot
* Added Max Length and Length Fade to trails and ara trails
* Fixed trail and ara trail ribbons folding over in tight turns; the texture now stays centred on the path there, and Squash Texture In Turns keeps the old look
* Fixed ara trail heads swinging round when the emitter stops suddenly, flickering when the head reaches the last point, and lagging a tick behind fast-turning blades with Local alignment
* Fixed the editor crashing when more material previews are on screen than it keeps, or when the post effect preview is resized
* Fixed some material previews staying blank when more of them are on screen than the editor keeps
* Fixed several v26.1.2.12 issues: looping sub-emitter copies not winding down with their host, the game stalling when a smoothed trail's head jumped far within one tick, negative prewarm, and camera anchors losing their camera after an editor seek

## v26.1.2.12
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
* Fixed trails stalling the game when their head jumps far within one tick
* Fixed preloading an effect failing with an error while the game shuts down
* Fixed mesh shapes under parallel simulation occasionally spawning from a mesh that was still being rebuilt
* Fixed a curve saved without keys failing to evaluate
* Fixed random gradient fields accepting a single gradient dropped on them
* Bump up ldlib2 to 26.1.2.49 and kilagraph to 26.1.0.18

## v26.1.2.11
* Added timeline sections (like Unreal montage sections): split a timeline into named sections that play once, repeat or loop until told to move on, so one effect can hold a start, a loop of any length and an end; edit and preview them in the timeline editor, and switch them from Java (FXRuntime.sections()) or with /photon fx section
* Added release sections: stopping an effect without force (such as destroy(false) or /photon fx remove ... false) plays its release section first, then lets it wind down
* Added a Drain exit mode to control clips: when the clip ends, its object stops emitting and the particles fade out instead of vanishing
* Added Loop and PingPong lifetime modes to particles, which keep cycling through their lifetime and only die once their emitter is stopped
* Fixed effects stopped without force misbehaving while they faded out: their timeline kept running and brought objects back, particles with a Start Lifetime of 0 never died, and lights went out early
* Fixed timeline animations stuttering when an effect plays at a rate other than 1
* Fixed /photon fx remove entity skipping the remaining targets after one that had no effects

## v26.1.2.10
* Allowed creating a ParticleEmitter directly from a ParticleConfig
* Fixed glTF models not reloading after their file is edited in the assets folder
* Fixed billboards not spinning when Rotation over Lifetime uses world or custom space
* Fixed the FXPack manager overflowing with many effects; it is now a resizable, scrollable window
* Fixed pasting onto a curve field reverting
* Fixed the FX instance Revert option missing when right-clicking inside an override row
* Fixed missing translations and some editor labels
* Bump up ldlib2

## v26.1.2.9
* Added FX instances (like Unity prefabs): place an .fx inside another effect, at any depth, and override, disable or delete what it places; only the overrides are saved, so it keeps following its source
* Added a new particle collision system with colliders, triggers, entities and fluids; collision is swept, so fast particles no longer pass through walls
* Added preloading effects ahead of their first play (FXHelper.preload), warming their shaders, textures and sub-emitter effects in the background
* Added converting an .fx into an editable project, from the File menu or the FXPack manager, and removing effects from an FXPack
* Added dynamic lights: clustered point and spot lights with voxel soft shadows, a Light object, particle light emission and lit particles
* Added volumetric lights and fog volumes
* Added dynamic lights to shader graphs (Dynamic Light node) and custom shaders
* Added KilaMaterial, a built-in all-in-one VFX material, with 27 presets grouped by category
* Added exporting a KilaMaterial as a shader graph, and an optional render state on shader graph materials
* Added a custom space to force, velocity, rotation and ara trail gravity
* Added copy, paste and duplicate for FX objects
* Fixed FXPack updates not taking effect until a resource reload
* Fixed stacked screen distortion falling back under after-pack shader packs
* Fixed ara trail physics stutter
* Fixed speed and loop being ignored by per-particle animation phase
* Fixed removed FX objects' children staying in the project and coming back after reopening
* Fixed hierarchy shortcuts doing nothing right after a context menu action
* Fixed integer literals in float math breaking particle and bloom shaders on GLSL ES translators (mobile launchers)
* Fixed fullscreen post effects drawing only the top-right quadrant
* Fixed beam raycast crashing and look-at facing aiming at the origin in the editor
* Fixed voxel shadows breaking into a grid while the view bobs
* Fixed light markers drawn with the view rotation applied twice
* Fixed a shadowed volumetric light breaking the editor scene
* Fixed bloom at full intensity blacking out everything below the threshold
* Fixed late-composited effects picking their layer and blend by what was drawn before them
* Bump up ldlib2 and kilagraph

## v26.1.2.3
* Added animated glTF models: rigged glb import, animation picker, per-particle animation phase and optional frame blend
* Added dynamic mesh injection, so other mods can feed geometry that changes while it is drawn
* Added optional soft particles to the texture and sprite materials
* Added mesh facing modes to the Model render mode, matching Unity's RenderAlignment
* Added editor keyboard shortcuts for the gizmo, scene view toggles and timeline transport
* Added a playback rate to FXRuntime, scaling the objects and the timeline clock together
* Improved the timeline transport with icon buttons, step and jump-to-end controls
* Fixed a missing material drawing models untransformed under GPU instancing
* Fixed model particles ignoring their parent's rotation and using XYZ euler order instead of Unity's ZXY
* Fixed shader graph texture parameters dropping the wrap and filter picked on them
* Fixed timeline ruler labels being clipped at the edges
* Fixed incorrect first frame data while delayed
* Bump up ldlib2 and kilagraph

## v26.1.2.2
* Added vertex tangent support
* Added glTF models
* Added FXSceneOptions
* Fixed object space on the Transform and View Direction nodes
* Fixed creating curves, materials and gradients from the asset browser

## v26.1.2.1
* Added HDR supports
* Added more shader nodes
* Cached the FX listing and dropped it on resource reload
* Added project icon
* Fixed sun bloom
* Rendered effects into the surface being drawn on rather than the game window

## v26.1.2.0
* Photon2 for 26.1+

## v2.2.2
* Fixed cloud rendering
* Added more iris compact
* Added node descriptions
