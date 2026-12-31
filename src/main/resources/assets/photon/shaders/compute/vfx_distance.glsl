#version 430

// How far every place of a box is from a mesh, below zero inside. One after the other:
// DISTANCE_TRIANGLES  each triangle tells the places right next to it, and notes where lines through the places,
//                     along each axis, go in and out
// DISTANCE_ROW        along one axis after the other: which of what the places of a row know is closest to each of them,
//                     and whether it is between going in and going out
// DISTANCE_FILL       measures, and has most of the axes say what is inside

layout(std430, binding = 0) readonly buffer Mesh {
    int vertices, parts;
    uint geometryAt, attributesAt, trianglesAt, edgesAt, listAt, tilesAt, texelsAt;
    float area, edgeLength;
    uint unused;
    vec4 low, high, origin;
    uint mesh[];
};

layout(std140, binding = 0) uniform Settings {
    vec3 from;
    float cell;
    ivec3 cells;
    int triangles;
    // how thick the surface is taken to be; 0 for a mesh that encloses something
    float shell;
    // how many share the work of one triangle
    int hands;
    // of a triangle's number, below how far it is
    int numberBits;
    int axis;
};

const uint NOTHING = 0xFFFFFFFFu;
// how far a triangle tells of itself, and how far from a place that can be
const float NEAR = 2.0;

int placeOf(ivec3 at) {
    return (at.z * cells.y + at.y) * cells.x + at.x;
}

// counted in places, the first of them at 0
vec3 cornerOf(uint triangle, uint corner) {
    uint at = geometryAt + mesh[trianglesAt + triangle * 4u + corner] * 6u;
    return (uintBitsToFloat(uvec3(mesh[at], mesh[at + 1u], mesh[at + 2u])) - from) / cell - 0.5;
}

vec3 onEdge(vec3 p, vec3 a, vec3 along) {
    return a + along * clamp(dot(p - a, along) / max(dot(along, along), 1e-20), 0.0, 1.0);
}

float squared(vec3 v) {
    return dot(v, v);
}

// the place of a triangle that is closest to p
vec3 closestOf(vec3 a, vec3 b, vec3 c, vec3 p) {
    vec3 u = b - a, v = c - a, q = p - a;
    vec3 facing = cross(u, v);
    float size = dot(facing, facing);
    // how much of b and of c there is in the place below it
    float ofB = dot(cross(q, v), facing), ofC = dot(cross(u, q), facing);
    if (size > 0.0 && ofB >= 0.0 && ofC >= 0.0 && ofB + ofC <= size) return p - facing * (dot(q, facing) / size);
    vec3 best = onEdge(p, a, u);
    vec3 other = onEdge(p, a, v);
    if (squared(other - p) < squared(best - p)) best = other;
    other = onEdge(p, b, c - b);
    return squared(other - p) < squared(best - p) ? other : best;
}

#ifdef DISTANCE_TRIANGLES
layout(local_size_x = 64) in;
layout(std430, binding = 1) buffer Closest { uint closest[]; };
layout(std430, binding = 2) buffer Crossings { uint crossings[]; };

// whether a line from p towards larger x crosses an edge, the same for both of the triangles it is of
bool crosses(vec2 p, vec2 a, vec2 b) {
    if (a.y > b.y || a.y == b.y && a.x > b.x) {
        vec2 other = a;
        a = b;
        b = other;
    }
    return (a.y > p.y) != (b.y > p.y) && p.x < a.x + (p.y - a.y) / (b.y - a.y) * (b.x - a.x);
}

void main() {
    uint triangle = gl_GlobalInvocationID.x / uint(hands);
    int hand = int(gl_GlobalInvocationID.x % uint(hands));
    if (triangle >= uint(triangles)) return;
    vec3 a = cornerOf(triangle, 0u), b = cornerOf(triangle, 1u), c = cornerOf(triangle, 2u);
    vec3 facing = cross(b - a, c - a);
    vec3 lowest = min(a, min(b, c));
    vec3 highest = max(a, max(b, c));
    vec3 across = abs(facing);
    int flattest = across.x > across.y && across.x > across.z ? 0 : across.y > across.z ? 1 : 2;
    if (across[flattest] == 0.0) return;
    for (int along = 0; along < 3; along++) {
        if (facing[along] == 0.0 || shell > 0.0 && along != flattest) continue;
        int u = (along + 1) % 3;
        int v = (along + 2) % 3;
        bool tells = along == flattest;
        ivec3 first = max(ivec3(tells ? floor(lowest) : ceil(lowest)), ivec3(0));
        ivec3 last = min(ivec3(tells ? ceil(highest) : floor(highest)), cells - 1);
        vec2 a2 = vec2(a[u], a[v]), b2 = vec2(b[u], b[v]), c2 = vec2(c[u], c[v]);
        vec2 slope = vec2(facing[u], facing[v]) / facing[along];
        for (int j = first[v] + hand; j <= last[v]; j += hands) {
            for (int i = first[u]; i <= last[u]; i++) {
                vec2 p = vec2(i, j);
                float at = clamp(a[along] - dot(slope, p - a2), lowest[along], highest[along]);
                ivec3 place;
                place[u] = i;
                place[v] = j;
                if (tells) {
                    int end = min(int(floor(at)) + 1, cells[along] - 1);
                    for (int k = max(int(floor(at)), 0); k <= end; k++) {
                        place[along] = k;
                        float far = distance(vec3(place), closestOf(a, b, c, vec3(place))) / NEAR;
                        if (far > 1.0) continue;
                        uint told = uint(far * float((1u << uint(31 - numberBits)) - 1u)) << uint(numberBits) | triangle;
                        atomicMin(closest[placeOf(place)], told);
                    }
                }
                bool within = crosses(p, a2, b2) != crosses(p, b2, c2);
                if (within == crosses(p, c2, a2)) continue;
                place[along] = clamp(int(floor(at)) + 1, 0, cells[along] - 1);
                atomicAdd(crossings[placeOf(place)], facing[along] < 0.0 ? 1u << uint(10 * along) : NOTHING << uint(10 * along));
            }
        }
    }
}
#endif

#ifdef DISTANCE_ROW
layout(local_size_x = 128) in;
layout(std430, binding = 1) buffer Closest { uint closest[]; };
layout(std430, binding = 2) buffer Crossings { uint crossings[]; };
layout(std430, binding = 3) buffer Points { uint points[]; };

shared uint numbers[128];
shared vec3 places[128];
shared int turns[128];

void main() {
    int own = int(gl_LocalInvocationID.x);
    int many = cells[axis];
    int u = (axis + 1) % 3;
    int v = (axis + 2) % 3;
    ivec3 place;
    place[axis] = own;
    place[u] = int(gl_WorkGroupID.x);
    place[v] = int(gl_WorkGroupID.y);
    int at = placeOf(place);
    float scale = float(max(cells.x, max(cells.y, cells.z)));
    uint field = uint(10 * axis);
    if (own < many) {
        uint number = closest[at];
        if (axis == 0) {
            if (number != NOTHING) {
                number &= (1u << uint(numberBits)) - 1u;
                places[own] = closestOf(cornerOf(number, 0u), cornerOf(number, 1u), cornerOf(number, 2u), vec3(place));
            }
        } else {
            uint point = points[at];
            places[own] = (vec3(point & 2047u, point >> 11 & 2047u, point >> 22) + 0.5) * scale / vec3(2048.0, 2048.0, 1024.0);
        }
        numbers[own] = number;
        turns[own] = int(crossings[at] >> field & 1023u) - 512;
    }
    memoryBarrierShared();
    barrier();
    if (own >= many) return;

    int best = -1;
    float nearest = 1e30;
    for (int off = 0; off < many; off++) {
        float least = max(float(off) - NEAR, 0.0);
        if (least * least >= nearest) break;
        for (int side = off == 0 ? 1 : -1; side <= 1; side += 2) {
            int other = own + off * side;
            if (other < 0 || other >= many || numbers[other] == NOTHING) continue;
            float far = squared(places[other] - vec3(place));
            if (far >= nearest) continue;
            nearest = far;
            best = other;
        }
    }
    if (best >= 0) {
        closest[at] = numbers[best];
        uvec3 point = uvec3(clamp(places[best] / scale, 0.0, 0.9999) * vec3(2048.0, 2048.0, 1024.0));
        points[at] = point.x | point.y << 11 | point.z << 22;
    }
    // those behind it, and those in front of it the other way round
    int balance = 0;
    for (int i = 0; i < many; i++) balance += i <= own ? turns[i] : -turns[i];
    crossings[at] = crossings[at] & ~(1023u << field) | uint(clamp(balance, -2, 2) + 2) << field;
}
#endif

#ifdef DISTANCE_FILL
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
layout(std430, binding = 1) readonly buffer Closest { uint closest[]; };
layout(std430, binding = 2) readonly buffer Crossings { uint crossings[]; };
layout(r32f, binding = 0) uniform writeonly image3D field;

void main() {
    ivec3 at = ivec3(gl_GlobalInvocationID);
    float nearest = 1e30;
    uint last = NOTHING;
    // what those beside it found may be closer still
    for (int i = 0; i < 7; i++) {
        ivec3 beside = at;
        if (i > 0) beside[(i - 1) / 2] += (i & 1) * 2 - 1;
        if (any(lessThan(beside, ivec3(0))) || any(greaterThanEqual(beside, cells))) continue;
        uint number = closest[placeOf(beside)];
        if (number == NOTHING || number == last) continue;
        last = number;
        nearest = min(nearest, squared(closestOf(cornerOf(number, 0u), cornerOf(number, 1u), cornerOf(number, 2u), vec3(at)) - vec3(at)));
    }
    float distance = min(sqrt(nearest), 1e6) * cell;
    uint turns = crossings[placeOf(at)];
    if (shell > 0.0) {
        distance -= shell;
    } else if (abs(int((turns & 1023u) + (turns >> 10 & 1023u) + (turns >> 20 & 1023u)) - 6) > 3) {
        distance = -distance;
    }
    imageStore(field, at, vec4(distance));
}
#endif
