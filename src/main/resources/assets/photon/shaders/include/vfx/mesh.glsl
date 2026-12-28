#moj_import <photon:vfx/common.glsl>

// A place on a mesh.
struct PD_Surface {
    vec3 position;
    vec3 normal;
    vec2 uv;
    vec4 color;
};

const PD_Surface PD_NO_SURFACE = PD_Surface(vec3(0.0), vec3(0.0, 1.0, 0.0), vec2(0.0), vec4(1.0));
