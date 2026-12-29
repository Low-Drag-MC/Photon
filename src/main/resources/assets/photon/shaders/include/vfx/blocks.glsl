// What the blocks around an effect are made of: see BlockData. Positions are in world axes from the effect's origin.
// A cell is a block of the window; its word: 20 bits where its shape is, 4 the height of its fluid in ninths, 2 which.

#moj_import <photon:vfx/sweep.glsl>

const uint PD_SHAPE = 0xFFFFFu;
const uint PD_FULL_SHAPE = 1u;
const int PD_BLOCKS = 1;
const int PD_FLUIDS = 2;

uint pd_blocksCell(ivec3 c) {
    return pd_blocksWord(c, uint((c.y & 15) << 8 | (c.z & 15) << 4 | (c.x & 15)));
}

float pd_fluidHeight(uint word) {
    return float(word >> 20u & 15u) / 9.0;
}

// 0 none, 1 water, 2 lava, 3 another one
int pd_fluidKind(uint word) {
    return int(word >> 24u & 3u);
}

void pd_box(uint at, out vec3 lo, out vec3 hi) {
    uvec3 w = uvec3(pd_shapes[at], pd_shapes[at + 1u], pd_shapes[at + 2u]);
    lo = vec3(w.x & 0xFFFFu, w.x >> 16u, w.y & 0xFFFFu) / 32768.0;
    hi = vec3(w.y >> 16u, w.z & 0xFFFFu, w.z >> 16u) / 32768.0;
}

bool pd_insideBlock(vec3 world) {
    vec3 p = world + pd_blocksOffset;
    ivec3 c = ivec3(floor(p));
    uint shape = pd_blocksCell(c) & PD_SHAPE;
    if (shape <= PD_FULL_SHAPE) return shape == PD_FULL_SHAPE;
    p -= vec3(c);
    uint boxes = pd_shapes[shape];
    for (uint i = 0u; i < boxes; i++) {
        vec3 lo, hi;
        pd_box(shape + 1u + i * 3u, lo, hi);
        if (all(greaterThanEqual(p, lo)) && all(lessThanEqual(p, hi))) return true;
    }
    return false;
}

// which fluid a point is in, and how far below its surface, looking up to 16 blocks up
int pd_insideFluid(vec3 world, out float depth) {
    vec3 p = world + pd_blocksOffset;
    ivec3 c = ivec3(floor(p));
    uint word = pd_blocksCell(c);
    int kind = pd_fluidKind(word);
    depth = 0.0;
    if (kind == 0 || p.y - float(c.y) > pd_fluidHeight(word)) return 0;
    float top = float(c.y) + pd_fluidHeight(word);
    for (int i = 1; i < 16 && (word >> 20u & 15u) == 9u; i++) {
        word = pd_blocksCell(c + ivec3(0, i, 0));
        if (pd_fluidKind(word) != kind) break;
        top = float(c.y + i) + pd_fluidHeight(word);
    }
    depth = top - p.y;
    return kind;
}

bool pd_blockOpen(ivec3 cell) {
    return (pd_blocksCell(cell) & PD_SHAPE) != PD_FULL_SHAPE;
}

// the sides of a cell that lead into another whole block
uint pd_closedSides(ivec3 cell) {
    uint closed = 0u;
    for (int a = 0; a < 3; a++) {
        ivec3 next = ivec3(0);
        next[a] = 1;
        if (!pd_blockOpen(cell + next)) closed |= 1u << uint(a);
        if (!pd_blockOpen(cell - next)) closed |= 8u << uint(a);
    }
    return closed;
}

void pd_sweepCell(vec3 from, vec3 way, vec3 lo, vec3 hi, ivec3 cell, inout PD_Hit hit) {
    bool inside = all(greaterThan(from, lo + PD_SKIN)) && all(lessThan(from, hi - PD_SKIN));
    pd_sweepBox(from, way, lo, hi, inside ? pd_closedSides(cell) : 0u, hit);
}

// A box that far either way. Which of the two it hit is in met.
PD_Hit pd_sweepBlocks(vec3 from, vec3 to, vec3 radius, int what, out int met) {
    PD_Hit hit = PD_MISS;
    met = 0;
    vec3 way = to - from;
    from += pd_blocksOffset;
    float far = dot(abs(from) + abs(way), vec3(1.0));
    if (pv_isNaN(far) || far > 1e9) return hit;
    radius = clamp(radius, vec3(0.0), vec3(1.0));
    // only the stretch within the window can hit anything, however long the way is
    float begin = 0.0;
    float end = 1.0;
    for (int a = 0; a < 3; a++) {
        float low = -radius[a] - from[a];
        float high = pd_blocksWide + radius[a] - from[a];
        if (way[a] == 0.0) {
            if (low > 0.0 || high < 0.0) return hit;
            continue;
        }
        begin = max(begin, min(low / way[a], high / way[a]));
        end = min(end, max(low / way[a], high / way[a]));
    }
    if (begin >= end) return hit;
    from += way * begin;
    way *= end - begin;
    vec3 reach = abs(way);
    int parts = clamp(int(ceil(max(reach.x, max(reach.y, reach.z)))), 1, int(pd_blocksWide) + 2);
    for (int part = 0; part < parts; part++) {
        // a later stretch of the way has nothing that comes sooner
        if (hit.time <= float(part) / float(parts)) break;
        vec3 a = from + way * (float(part) / float(parts));
        vec3 b = from + way * (float(part + 1) / float(parts));
        ivec3 first = ivec3(floor(min(a, b) - radius - PD_SKIN));
        ivec3 last = ivec3(floor(max(a, b) + radius + PD_SKIN));
        for (int y = first.y; y <= last.y; y++) for (int z = first.z; z <= last.z; z++) for (int x = first.x; x <= last.x; x++) {
            ivec3 cell = ivec3(x, y, z);
            uint word = pd_blocksCell(cell);
            uint shape = (what & PD_BLOCKS) != 0 ? word & PD_SHAPE : 0u;
            uint boxes = shape == 0u ? 0u : pd_shapes[shape];
            float before = hit.time;
            for (uint i = 0u; i < boxes; i++) {
                vec3 lo, hi;
                pd_box(shape + 1u + i * 3u, lo, hi);
                pd_sweepCell(from, way, vec3(cell) + lo - radius, vec3(cell) + hi + radius, cell, hit);
            }
            if (hit.time < before) met = PD_BLOCKS;
            if ((what & PD_FLUIDS) != 0 && pd_fluidKind(word) != 0) {
                before = hit.time;
                pd_sweepCell(from, way, vec3(cell) - radius, vec3(cell) + vec3(1.0, pd_fluidHeight(word), 1.0) + radius, cell, hit);
                if (hit.time < before) met = PD_FLUIDS;
            }
        }
    }
    if (hit.time <= 1.0) hit.time = begin + hit.time * (end - begin);
    return hit;
}

PD_Hit pd_sweepBlocks(vec3 from, vec3 to, vec3 radius, int what) {
    int met;
    return pd_sweepBlocks(from, to, radius, what, met);
}

// a ball is taken for a cube of the same width
PD_Hit pd_sweepBlocks(vec3 from, vec3 to, float radius, int what, out int met) {
    return pd_sweepBlocks(from, to, vec3(radius), what, met);
}

PD_Hit pd_sweepBlocks(vec3 from, vec3 to, float radius, int what) {
    int met;
    return pd_sweepBlocks(from, to, radius, what, met);
}

// What share of a way down it is to the first ground: more than 1 when there is none, below zero when it begins inside of something.
float pd_groundBelow(vec3 from, vec3 to, int what) {
    float depth;
    vec3 inside = from - pv_direction(to - from) * PD_SKIN;
    if ((what & PD_BLOCKS) != 0 && pd_insideBlock(inside)) return -1.0;
    if ((what & PD_FLUIDS) != 0 && pd_insideFluid(inside, depth) != 0) return -1.0;
    return pd_sweepBlocks(from, to, 0.0, what).time;
}
