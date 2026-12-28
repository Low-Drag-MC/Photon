// See RopeBlock.

/** A point of a rope in the middle of the four closest to it. */
struct PD_Rope {
    vec3 at[5];
    bool there[5];
    bool held[5];
    float length;
    float stiffness;
    float bend;
    // where to for two in the same place
    vec3 luck;
};

// what one round leaves is mostly the same error along the whole rope: going farther than there takes it out sooner
const float PD_ROPE_BEYOND = 1.5;

vec3 pd_ropePull(PD_Rope rope, int i, vec3 from, int j, vec3 to) {
    if (rope.held[i] || !rope.there[j]) return from;
    vec3 way = to - from;
    float distance = length(way);
    if (distance < 1e-6) {
        way = rope.luck * rope.length * (i < j ? 1e-2 : -1e-2);
        distance = max(length(way), 1e-9);
    }
    return from + way * ((distance - rope.length) / distance * (rope.held[j] ? 1.0 : 0.5) * PD_ROPE_BEYOND * rope.stiffness);
}

/** How far the second of three is from being between the others. */
vec3 pd_ropeBow(PD_Rope rope, int i) {
    return rope.there[i - 1] && rope.there[i] && rope.there[i + 1] ? rope.at[i] - 0.5 * (rope.at[i - 1] + rope.at[i + 1]) : vec3(0.0);
}

/**
 * Where the point gets to. First come the pieces that start at an even place, then those between them, which find the
 * others done: what the next one does about its own is easily told from here.
 *
 * @param rooted whether it bends as something that is held at its beginning. Each point then goes on from those before
 *               it, which reaches the end in no time but pushes the rope around when nothing holds it
 */
vec3 pd_ropeSolve(PD_Rope rope, int place, bool rooted) {
    int first = place % 2 == 0 ? 3 : 1, second = 4 - first, beyond = 2 * second - 2;
    vec3 here = pd_ropePull(rope, 2, rope.at[2], first, rope.at[first]);
    vec3 there = pd_ropePull(rope, second, rope.at[second], beyond, rope.at[beyond]);
    here = pd_ropePull(rope, 2, here, second, there);
    if (!rooted) return here + (pd_ropeBow(rope, 1) + pd_ropeBow(rope, 3) - 2.0 * pd_ropeBow(rope, 2)) * (rope.bend * 0.23);
    vec3 way = rope.at[1] - rope.at[0];
    float distance = length(way);
    if (!rope.there[0] || !rope.there[1] || distance < 1e-6) return here;
    return mix(here, rope.at[1] + way * (rope.length / distance), rope.bend);
}

/** However few the rounds, nothing is farther from a held end than the rope is long. */
vec3 pd_ropeReach(PD_Rope rope, vec3 here, vec3 end, int places) {
    vec3 way = here - end;
    float distance = length(way), most = float(places) * rope.length * (2.0 - rope.stiffness);
    return distance > most ? end + way * (most / distance) : here;
}
