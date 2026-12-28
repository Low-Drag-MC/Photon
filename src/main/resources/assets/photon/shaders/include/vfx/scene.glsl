// The picture drawn so far and how far away what it shows is: see SceneData. Positions count from the effect's
// origin, places in the picture from 0 to 1. The textures may show other things around it.

vec2 pd_scenePixel() {
    return 1.0 / (vec2(textureSize(pd_sceneDepthTexture, 0)) * pd_scenePart.zw * pd_sceneScale);
}

vec2 pd_sceneInside(vec2 uv) {
    vec2 edge = 0.5 * pd_scenePixel();
    return pd_scenePart.xy + clamp(uv, edge, 1.0 - edge) * pd_scenePart.zw;
}

// the depth buffer's value, 1 where there is nothing
float pd_sceneRaw(vec2 uv) {
    return pd_sceneThere == 0 ? 1.0 : textureLod(pd_sceneDepthTexture, pd_sceneInside(uv) * pd_sceneScale, 0.0).r;
}

vec3 pd_sceneColor(vec2 uv) {
    return pd_sceneThere == 0 ? vec3(0.0) : textureLod(pd_sceneColorTexture, pd_sceneInside(uv), 0.0).rgb;
}

vec3 pd_scenePoint(vec2 uv, float raw) {
    vec4 p = pd_sceneFromClip * vec4(vec3(uv, raw) * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

// false where a point is not in the picture
bool pd_sceneUv(vec3 world, out vec2 uv) {
    vec4 clip = pd_sceneToClip * vec4(world, 1.0);
    uv = clip.xy / max(clip.w, 1e-6) * 0.5 + 0.5;
    return pd_sceneThere != 0 && clip.w > 0.0 && all(lessThan(abs(clip.xy), clip.ww));
}

float pd_sceneAway(vec3 world) {
    return dot(world - pd_sceneEye, pd_sceneForward);
}

// from the two neighbours that are most likely on the same surface
vec3 pd_sceneNormal(vec2 uv, vec3 point) {
    vec2 pixel = pd_scenePixel();
    vec2 dx = vec2(pixel.x, 0.0);
    vec2 dy = vec2(0.0, pixel.y);
    vec3 right = pd_scenePoint(uv + dx, pd_sceneRaw(uv + dx)) - point;
    vec3 left = point - pd_scenePoint(uv - dx, pd_sceneRaw(uv - dx));
    vec3 up = pd_scenePoint(uv + dy, pd_sceneRaw(uv + dy)) - point;
    vec3 down = point - pd_scenePoint(uv - dy, pd_sceneRaw(uv - dy));
    vec3 x = abs(pd_sceneAway(right + pd_sceneEye)) < abs(pd_sceneAway(left + pd_sceneEye)) ? right : left;
    vec3 y = abs(pd_sceneAway(up + pd_sceneEye)) < abs(pd_sceneAway(down + pd_sceneEye)) ? up : down;
    return pv_direction(cross(x, y));
}

// What is seen is taken to be that thick.
PD_Hit pd_sweepScene(vec3 from, vec3 to, float radius, float thickness) {
    PD_Hit hit = PD_MISS;
    vec2 uv;
    if (!pd_sceneUv(to, uv)) return hit;
    float raw = pd_sceneRaw(uv);
    if (raw >= 1.0) return hit;
    vec3 point = pd_scenePoint(uv, raw);
    float behind = pd_sceneAway(to) - pd_sceneAway(point);
    if (behind > thickness + length(to - from)) return hit;
    vec3 normal = pd_sceneNormal(uv, point);
    float before = dot(from - point, normal) - radius;
    float after = dot(to - point, normal) - radius;
    if (after >= 0.0) return hit;
    if (before < 0.0) {
        pd_stuck(to - from, normal, -before, hit);
    } else {
        pd_nearer(before / (before - after), normal, 0.0, hit);
    }
    return hit;
}
