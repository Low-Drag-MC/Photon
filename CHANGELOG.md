# Changelog
## v2.2.14
* Added Frame and Fixed Rate sampling to trails and ara trails: they also record the path between ticks, so a fast swing keeps its arc instead of turning into straight segments, at the exact poses an animation system such as EntityStudio reports
* Added a Camera Relative Position GPU data channel, exact at any distance from the world origin
* Improved precision far from the world origin: each effect keeps an origin of its own, so particles, trails, ara trails, beams, sorting, KilaMaterial box projections and world UVs, shader graphs and post effects no longer jitter or drift there
* Fixed ara trails with View alignment flipping and tearing at the head between ticks, textures jittering as the tail shrinks, and color over segment time flickering at the head
* Fixed constant vertex colors sometimes coming out one step darker after ara trail smoothing or a gradient, which made shaders that read the color as data flicker
* Bump up ldlib2 to 2.2.52 and kilagraph to 21.1.0.20
