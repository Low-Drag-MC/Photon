// The spaces that particles fill with gas: see SmokeSpaces.

struct PS_Space {
    // where from, in cells; how far it has come, in blocks
    vec4 place;
    // density comes last
    vec4 color;
    // how fast it gets that dense, how deep its edge is, how much harder up and down are than sideways, how uneven it is
    vec4 manner;
    // 0 for none
    uint key;
    // cubic blocks, and blocks a second
    float volume;
    float speed;
    // of two by two by two cells it has reached, and the least that is left of its reach in any of them, in 256ths
    uint count;
    int least;
    // seconds until a hole in it is closed
    float lasting;
};

// what is taken away is counted up to here, as the power of e by which it gets thinner
const float PS_DEEPEST_HOLE = 6.0;

layout(std430, binding = 6) PS_SPACES_ACCESS buffer PS_Spaces { PS_Space ps_spaces[PS_MOST_SPACES]; };
