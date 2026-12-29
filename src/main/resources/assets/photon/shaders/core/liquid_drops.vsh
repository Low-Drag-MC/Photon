#version 330 core

// A rectangle just in front of a drop, no larger than the drop looks from the eye.

#moj_import <photon:liquid_view.glsl>

uniform mat4 ModelViewMat;

// from the camera along the world's axes, and the radius
layout(location = 0) in vec4 Place;
// the way it is longer or flatter in, and how much
layout(location = 1) in vec3 Axis;
// that of blocks, how much of it is among others, that of the sky
layout(location = 2) in vec4 Light;
layout(location = 3) in vec4 Color;
// how much of its ball is its own, what is random about it, foam, glow
layout(location = 4) in vec4 Rest;

flat out vec4 drop;
flat out vec4 axis;
flat out vec4 dropColor;
flat out vec4 dropRest;
flat out vec3 dropLight;
out vec3 onQuad;

void main() {
    vec3 middle = (ModelViewMat * vec4(Place.xyz, 1.0)).xyz;
    // a drop on its own that comes close to the eye would hide all the rest
    float radius = Place.w * mix(smoothstep(0.2, 1.4, length(RayEye.w > 0.5 ? vec3(9.0) : RayEye.xyz - middle)), 1.0, Light.y / 255.0);
    float ratio = max(length(Axis), 1e-3);
    vec3 way = mat3(ModelViewMat) * Axis / ratio;
    drop = vec4(middle, radius);
    axis = vec4(way, ratio);
    dropColor = Color;
    dropRest = Rest;
    dropLight = Light.xzy / vec3(240.0, 240.0, 255.0);

    vec3 off = RayEye.xyz - middle;
    float away = liquid_parallel() ? liquid_away(middle) : length(off);
    vec3 towards = liquid_parallel() ? -RayAhead.xyz : off / max(away, 1e-6);
    vec3 u = way - towards * dot(way, towards);
    if (dot(u, u) < 1e-4) u = cross(towards, abs(towards.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0));
    u = normalize(u);
    vec3 v = cross(towards, u);
    vec3 along = vec3(dot(way, u), dot(way, v), dot(way, towards));
    vec3 reach = radius * sqrt(max(1.0 + (ratio * ratio - 1.0) * along * along, 1e-6));
    float before = away - reach.z;
    // from inside of it there is nothing to see
    if (radius <= 0.0 || before < 0.06) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        onQuad = vec3(0.0);
        return;
    }
    float narrower = liquid_parallel() ? 1.0 : before / sqrt(max(away * away - reach.z * reach.z, 1e-8));
    vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2.0 - 1.0;
    onQuad = middle + towards * reach.z + (u * (corner.x * reach.x) + v * (corner.y * reach.y)) * (narrower * 1.03);
    gl_Position = ProjMat * vec4(onQuad, 1.0);
}
