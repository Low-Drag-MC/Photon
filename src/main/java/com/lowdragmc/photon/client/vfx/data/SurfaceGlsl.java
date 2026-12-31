package com.lowdragmc.photon.client.vfx.data;

/** What {@link BodyData} declares for bodies of any shape: their surfaces are behind them in the same buffer. */
final class SurfaceGlsl {
    /** @see com.lowdragmc.photon.client.collision.Surface#write */
    static final String BODIES = """
            layout(std430, binding = @binding) readonly buffer PD_@name { int pd_@nameCount; int pd_@nameUnused[3]; PD_Body pd_@name[@most]; uint pd_@nameMore[]; };

            vec4 pd_@nameFour(int at) {
                return uintBitsToFloat(uvec4(pd_@nameMore[at], pd_@nameMore[at + 1], pd_@nameMore[at + 2], pd_@nameMore[at + 3]));
            }

            // that of two places beside each other
            vec2 pd_@namePair(int first, ivec3 size, ivec3 cell) {
                int at = (cell.z * size.y + cell.y) * size.x + cell.x;
                vec2 low = unpackHalf2x16(pd_@nameMore[first + 8 + (at >> 1)]);
                return (at & 1) == 0 ? low : vec2(low.y, unpackHalf2x16(pd_@nameMore[first + 9 + (at >> 1)]).x);
            }

            // how far from the surface a point is, in the axes of the body
            float pd_@nameField(int first, vec3 point) {
                vec4 start = pd_@nameFour(first);
                ivec3 size = ivec3(pd_@nameMore[first + 4], pd_@nameMore[first + 5], pd_@nameMore[first + 6]);
                vec3 place = (point - start.xyz) / start.w;
                vec3 held = clamp(place, vec3(0.0), vec3(size - 1));
                ivec3 cell = min(ivec3(held), size - 2);
                vec3 part = held - vec3(cell);
                vec2 near = mix(pd_@namePair(first, size, cell), pd_@namePair(first, size, cell + ivec3(0, 1, 0)), part.y);
                vec2 far = mix(pd_@namePair(first, size, cell + ivec3(0, 0, 1)), pd_@namePair(first, size, cell + ivec3(0, 1, 1)), part.y);
                vec2 both = mix(near, far, part.z);
                float inside = mix(both.x, both.y, part.x);
                float away = distance(place, held) * start.w;
                return away > 0.0 ? length(vec2(away, inside)) : inside;
            }

            // the way out, and how much farther each block along it is: less than one between two walls
            vec4 pd_@nameSlope(int first, vec3 point) {
                float cell = uintBitsToFloat(pd_@nameMore[first + 3]);
                vec2 k = vec2(0.5 * cell, 0.0);
                vec3 slope = vec3(pd_@nameField(first, point + k.xyy) - pd_@nameField(first, point - k.xyy),
                        pd_@nameField(first, point + k.yxy) - pd_@nameField(first, point - k.yxy),
                        pd_@nameField(first, point + k.yyx) - pd_@nameField(first, point - k.yyx));
                return vec4(pv_direction(slope), clamp(length(slope) / cell, 0.5, 1.0));
            }

            void pd_@nameSweepField(int first, vec3 from, vec3 way, float radius, inout PD_Hit hit) {
                float whole = length(way);
                float away = pd_@nameField(first, from) - radius;
                if (away < -PD_SKIN) {
                    vec4 slope = pd_@nameSlope(first, from);
                    if (dot(way, slope.xyz) < -away / slope.w) {
                        pd_nearer(0.0, slope.xyz, -away / slope.w, hit);
                        return;
                    }
                }
                if (whole <= PD_SLIDE) return;
                float cell = uintBitsToFloat(pd_@nameMore[first + 3]);
                // seen from there, the two sides of something thin are not mixed up
                float before = max(0.75 * cell - radius, 0.0);
                float gone = 0.0, held = 0.0;
                for (int i = 0; i < 128; i++) {
                    if (away >= -PD_SKIN) held = gone;
                    if (away <= PD_SKIN) {
                        vec3 normal = pd_@nameSlope(first, from + way * (max(gone - before, 0.0) / whole)).xyz;
                        if (dot(way, normal) < -PD_SLIDE) {
                            pd_nearer(held / whole, normal, 0.0, hit);
                            return;
                        }
                    }
                    if (gone >= whole) return;
                    float next = min(max(abs(away), away <= PD_SKIN ? 0.25 * cell : 0.05 * cell), whole - gone);
                    float then = pd_@nameField(first, from + way * ((gone + next) / whole)) - radius;
                    if (then < 0.0 && away > 0.0) {
                        next *= away / (away - then);
                        then = 0.0;
                    }
                    gone += next;
                    away = then;
                }
                // so long beside it: that far, and not through what comes next
                vec3 ahead = way / whole;
                vec3 slope = pd_@nameSlope(first, from + way * (held / whole)).xyz;
                pd_nearer(held / whole, pv_direction(slope - ahead * dot(slope, ahead)), 0.0, hit);
            }

            void pd_@nameMeet(int i, vec3 from, vec3 to, float radius, float dt, inout PD_Hit hit) {
                PD_Body body = pd_@name[i];
                if (body.shape < 3) {
                    pd_sweepBody(body, from, to, radius, dt, hit);
                    return;
                }
                vec3 way;
                vec3 at = pd_seenFrom(body, from, to, dt, way);
                vec3 reach = body.extent + radius + PD_SKIN;
                if (any(greaterThan(min(at, at + way), reach)) || any(lessThan(max(at, at + way), -reach))) return;
                PD_Hit own = pd_unmet(hit);
                if (body.shape == 4) {
                    pd_@nameSweepField(body.first, at, way, radius, own);
                } else {
                    PD_Cut cut = PD_UNCUT;
                    for (int side = 0; side < body.count; side++) {
                        vec4 plane = pd_@nameFour(body.first + side * 4);
                        if (!pd_cut(dot(plane.xyz, at) - plane.w - radius, -dot(plane.xyz, way), plane.xyz, cut)) return;
                    }
                    pd_cutThrough(way, cut, own);
                }
                pd_met(body, from, to, own, hit);
            }

            float pd_@nameDistance(int i, vec3 point) {
                PD_Body body = pd_@name[i];
                if (body.shape < 3) return pd_bodyDistance(body, point);
                vec3 p = pv_rotate(pv_conjugate(body.turn), point - body.center);
                if (body.shape == 4) return pd_@nameField(body.first, p);
                float away = -1e9;
                for (int side = 0; side < body.count; side++) {
                    vec4 plane = pd_@nameFour(body.first + side * 4);
                    away = max(away, dot(plane.xyz, p) - plane.w);
                }
                return away;
            }

            bool pd_@nameHolds(int i, vec3 point) {
                PD_Body body = pd_@name[i];
                if (body.shape > 2 && any(greaterThan(abs(pv_rotate(pv_conjugate(body.turn), point - body.center)), body.extent))) return false;
                return pd_@nameDistance(i, point) < 0.0;
            }
            """.replace("@most", "" + BodyData.MOST);

    private SurfaceGlsl() {
    }
}
