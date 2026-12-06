# Changelog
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
