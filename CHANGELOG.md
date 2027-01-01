# Changelog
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
