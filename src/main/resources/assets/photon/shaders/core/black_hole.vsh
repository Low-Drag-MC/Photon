#version 330 core

#moj_import <photon:particle.glsl>

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float GameTime;
uniform float Horizon;
uniform float Bending;
uniform float DiskInner;
uniform float DiskOuter;
uniform float Thickness;
uniform float Density;
uniform float Speed;
uniform float Brightness;
uniform float RingBrightness;
uniform vec3 InnerColor;
uniform vec3 MiddleColor;
uniform vec3 OuterColor;

out vec3 place;
out vec3 outwards;
flat out vec4 tint;
// from where the camera is the origin to where the hole is, its horizon being at a distance of 1, and back
flat out mat4 toHole;
flat out mat4 fromHole;
// how far it reaches, how much it bends, the disk's inner and outer edge
flat out vec4 shape;
// how thick the disk is and how dense, how far it has turned, how bright it is
flat out vec4 disk;
// the last of the first: how bright the ring of light is
flat out vec4 inner;
flat out vec3 middle;
flat out vec3 outer;

void main() {
    ParticleData data = getParticleData();
    gl_Position = ProjMat * ModelViewMat * vec4(data.Position, 1.0);
    place = data.Position;
    outwards = data.Normal;
    tint = data.Color;

    // see BlackHoleLookBlock; without it the material's own values count
    vec4 a = photon_custom_data(0), b = photon_custom_data(1), c = photon_custom_data(2), d = photon_custom_data(3);
    bool given = b.w > 0.0;
    float horizon = max(given ? a.x : Horizon, 1e-4);
    shape = vec4(0.5 / horizon, given ? a.yzw : vec3(Bending, DiskInner, DiskOuter));
    disk = given ? b : vec4(Thickness, Density, GameTime * 1200.0 * Speed, Brightness);
    inner = given ? c : vec4(InnerColor, RingBrightness);
    outer = given ? d.rgb : OuterColor;
    middle = given ? mod(floor(d.w / vec3(1.0, 256.0, 65536.0)), 256.0) / 255.0 : MiddleColor;
    toHole = mat4(vec4(1.0 / horizon, 0.0, 0.0, 0.0), vec4(0.0, 1.0 / horizon, 0.0, 0.0), vec4(0.0, 0.0, 1.0 / horizon, 0.0), vec4(0.0, 0.0, 0.0, 1.0)) * photon_worldToObject();
    fromHole = photon_objectToWorld() * mat4(vec4(horizon, 0.0, 0.0, 0.0), vec4(0.0, horizon, 0.0, 0.0), vec4(0.0, 0.0, horizon, 0.0), vec4(0.0, 0.0, 0.0, 1.0));
}
