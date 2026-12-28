#moj_import <photon:vfx/common.glsl>

struct PD_Surface {
    vec3 position;
    vec3 normal;
    vec2 uv;
    vec4 color;
    // where the texture's top is from there, and how wide and high one of its texels is in blocks; 0 without a texture
    vec3 up;
    vec2 texel;
    // false for a mesh without any
    bool there;
};

const PD_Surface PD_NO_SURFACE = PD_Surface(vec3(0.0), vec3(0.0, 1.0, 0.0), vec2(0.0), vec4(1.0), vec3(0.0, 1.0, 0.0), vec2(0.0), false);
