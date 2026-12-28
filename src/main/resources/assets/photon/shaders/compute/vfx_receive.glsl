#version 430

// Hands the cells of a grid what particles have left for them since the last step. A number is two words, the lower
// first, of which 2^20 is one: enough of them added up in any order come to the same.
layout(local_size_x = 64) in;

layout(std430, binding = 0) buffer Deposits { uint deposits[]; };
layout(std430, binding = 1) buffer Attributes { uint attributes[]; };
layout(std430, binding = 2) readonly buffer State { uint state[]; };

layout(std140, binding = 0) uniform Settings {
    int cells;
    int stride;
    int wide;
    int count;
    // where in a cell it goes, its components, where in the deposits it is, and 1 for the average of all plus 2 for
    // whole numbers
    ivec4 entries[8];
};

float take(int at) {
    uint low = deposits[at], high = deposits[at + 1];
    if ((low | high) == 0u) return 0.0;
    deposits[at] = 0u;
    deposits[at + 1] = 0u;
    bool below = int(high) < 0;
    if (below) {
        low = ~low + 1u;
        high = ~high + (low == 0u ? 1u : 0u);
    }
    float sum = (float(high) * 4294967296.0 + float(low)) / 1048576.0;
    return below ? -sum : sum;
}

void main() {
    int n = int(gl_GlobalInvocationID.x);
    // before the first step there are no cells to take it
    if (n >= cells || state[STEPS] == 0u) return;
    for (int i = 0; i < count; i++) {
        ivec4 entry = entries[i];
        bool average = (entry.w & 1) != 0;
        int from = n * wide + entry.z, to = n * stride + entry.x;
        float weight = average ? take(from + entry.y * 2) : 1.0;
        for (int k = 0; k < entry.y; k++) {
            float sum = take(from + k * 2);
            if (weight <= 0.0) continue;
            if ((entry.w & 2) != 0) {
                int before = int(attributes[to + k]);
                attributes[to + k] = uint(average ? int(round(mix(float(before), sum / weight, min(weight, 1.0)))) : before + int(round(sum)));
            } else {
                float before = uintBitsToFloat(attributes[to + k]);
                attributes[to + k] = floatBitsToUint(average ? mix(before, sum / weight, min(weight, 1.0)) : before + sum);
            }
        }
    }
}
