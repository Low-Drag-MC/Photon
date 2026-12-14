# Changelog
## v2.2.13
* Added a texture library: import PNG files and drag them onto any texture slot
* Added Max Length and Length Fade to trails and ara trails
* Fixed trail and ara trail ribbons folding over in tight turns; the texture now stays centred on the path there, and Squash Texture In Turns keeps the old look
* Fixed ara trail heads swinging round when the emitter stops suddenly, flickering when the head reaches the last point, and lagging a tick behind fast-turning blades with Local alignment
* Fixed effects vanishing after Iris rebuilt its pipeline (the R key, or turning shaders off and on)
* Fixed several v2.2.12 issues: looping sub-emitter copies not winding down with their host, the game stalling when a smoothed trail's head jumped far within one tick, negative prewarm, and camera anchors losing their camera after an editor seek
