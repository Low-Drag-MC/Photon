# Changelog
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
