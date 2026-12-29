// Between the pixels of the view and places in view space. Java side: ViewRays.

// where it is in the window, in pixels, and how many of a picture's there are for one of those
uniform vec4 LiquidView;
uniform float LiquidScale;
uniform mat4 ProjMat;
// w is 1 where all rays are parallel
uniform vec4 RayEye;
// w is what a distance is multiplied by for a depth, and what is added for the next one
uniform vec4 RayAhead;
uniform vec4 RayRight;
uniform vec3 RayUp;

bool liquid_parallel() {
    return RayEye.w > 0.5;
}

vec3 liquid_across(vec2 pixel) {
    vec2 at = pixel / LiquidView.zw * 2.0 - 1.0;
    return RayRight.xyz * at.x + RayUp * at.y;
}

// what is seen at a pixel of the view that far away
vec3 liquid_place(vec2 pixel, float away) {
    vec3 across = liquid_across(pixel);
    return RayEye.xyz + (liquid_parallel() ? RayAhead.xyz * away + across : (RayAhead.xyz + across) * away);
}

float liquid_away(vec3 place) {
    return liquid_parallel() ? dot(place, RayAhead.xyz) : (ProjMat * vec4(place, 1.0)).w;
}

float liquid_depth(float away) {
    return 0.5 + 0.5 * (liquid_parallel() ? RayAhead.w * away + RayRight.w : RayAhead.w + RayRight.w / away);
}

float liquid_undepth(float depth) {
    float z = depth * 2.0 - 1.0;
    return liquid_parallel() ? (z - RayRight.w) / RayAhead.w : RayRight.w / min(z - RayAhead.w, -1e-7);
}

// how many pixels of the view a block takes up at that distance
float liquid_pixels(float away) {
    return 0.5 * LiquidView.w * abs(length(ProjMat[1].xyz)) / (liquid_parallel() ? 1.0 : away);
}

// where a place of the view is in a texture that covers the whole window
vec2 liquid_inWindow(vec2 pixel, sampler2D window) {
    return (LiquidView.xy + pixel) / vec2(textureSize(window, 0));
}
