package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels.Kind;
import com.lowdragmc.photon.client.gameobject.particle.renderer.RibbonSection;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import java.util.List;
import java.util.Map;

import static com.lowdragmc.photon.client.vfx.attribute.VFXAttributes.*;

/**
 * Ribbons on the GPU, for the trail variants of Photon's vertex shader. Three kernels: one lists the particles by the
 * ribbon they belong to and their place in it, to be sorted; the output's own turns each into a point; the last makes
 * a segment of every point and the one after it. Where the way a ribbon lies is carried along it, one more goes before the last.
 *
 * <p>⚠️ MIRRORS the TRAIL_INSTANCE and RIBBON_SHAPE_INSTANCE branches of {@code particle.glsl},
 * {@code TrailInstanceRenderer}, {@code RibbonShapeRenderer} and {@code RibbonSides}.</p>
 */
public final class RibbonGlsl {
    static final List<VFXAttribute> READS = List.of(STRIP_INDEX, STRIP_POSITION, STRIP_COORDINATE);

    /** A point between the kernels: place, half the width, color, ribbon, coordinate, life, light. */
    private static final int POINT_WORDS = 12;
    private static final int CUSTOM_WORDS = 16;
    /** Where it faces, all zero for the camera, and how far it is twisted. */
    private static final int SECTION_WORDS = 4;

    /** Storage of the last kernel, which has no particle to read. */
    public static final int POINTS = 0;
    public static final int TEXELS = 7;

    private RibbonGlsl() {
    }

    public static int pointWords(CompiledVFX.Ribbon ribbon, boolean custom) {
        return POINT_WORDS + (custom ? CUSTOM_WORDS : 0) + (ribbon.section() == null ? 0 : SECTION_WORDS);
    }

    /** Point index and light; of a band v at both sides, too. */
    static int segmentWords(CompiledVFX.Ribbon ribbon) {
        return ribbon.section() == null ? 4 : 2;
    }

    /** What the vertex shader has for each segment: the two points it joins, for a band also those before and after them. */
    public static int segmentPoints(CompiledVFX.Ribbon ribbon) {
        return ribbon.section() == null ? 4 : 2;
    }

    public static int segmentTexels(CompiledVFX.Ribbon ribbon) {
        return ribbon.section() == null ? 4 * 3 : 2 * 5;
    }

    private static final String ORDER_BUFFER = """
            layout(std430, binding = 7) buffer PV_Order {
                uint pv_visible;
                uint pv_orderUnused0;
                uint pv_orderUnused1;
                uint pv_orderUnused2;
                uvec4 pv_order[];
            };
            """;

    public static String orderProgram(CompiledVFX.ParticleSystem system, CompiledVFX.Ribbon ribbon) {
        var layout = system.layout();
        var sb = new StringBuilder("#version 430\nlayout(local_size_x = ").append(KernelInterface.GROUP_SIZE)
                .append(") in;\n").append(KernelInterface.capacity(system.capacity()))
                .append(KernelInterface.STATE_DECLARATION).append(KernelInterface.PARTICLE_BUFFERS).append(ORDER_BUFFER);
        sb.append("""
                void main() {
                    uint pv_n = gl_GlobalInvocationID.x;
                    if (pv_n >= pv_alive) return;
                    uint pv_slot = pv_lists[PV_CAPACITY * (1u + pv_list) + pv_n];
                """).append("    uint pv_at = ").append(layout.address("pv_slot")).append(";\n");
        for (var attribute : List.of(STRIP_INDEX, STRIP_POSITION, PARTICLE_ID)) {
            sb.append("    ").append(attribute.type().glsl()).append(' ').append(attribute.variable()).append(" = ")
                    .append(layout.has(attribute) ? layout.load("pv_attributes", "pv_at", attribute) : attribute.initial())
                    .append(";\n");
        }
        if (ribbon.connect().equals(RibbonOutputContext.BY_POSITION)) {
            // bits that order like the floats do, below zero too
            sb.append("""
                        uint pv_bits = floatBitsToUint(p_stripPosition);
                        uint pv_key = pv_bits ^ ((pv_bits >> 31u) != 0u ? 0xFFFFFFFFu : 0x80000000u);
                    """);
        } else {
            sb.append("    uint pv_key = uint(p_particleId);\n");
        }
        return sb.append("""
                    pv_order[atomicAdd(pv_visible, 1u)] = uvec4(uint(p_stripIndex), pv_key, pv_slot, 0u);
                }
                """).toString();
    }

    /** What an output with a section of its own works out for each particle. */
    static String sectionDeclarations(CompiledVFX.Ribbon ribbon) {
        return ribbon.section() == null ? "" : "vec3 pv_facing = vec3(0.0);\nfloat pv_twist = 0.0;\n";
    }

    static String pointDeclarations(CompiledVFX.Ribbon ribbon) {
        return """
                layout(std430, binding = 3) writeonly buffer PV_Points { uint pv_points[]; };
                layout(std430, binding = 4) buffer PV_DrawArguments { uint pv_drawArguments[]; };
                """ + sectionDeclarations(ribbon) + ORDER_BUFFER + """
                #define PV_COUNT pv_visible
                #define PV_SLOT(n) pv_order[n].z
                """;
    }

    static String point(CompiledVFX.Ribbon ribbon, String light, boolean custom) {
        var words = new OutputGlsl.Words("pv_points", pointWords(ribbon, custom));
        words.vector("pv_center", 3);
        words.word("floatBitsToUint(p_alive ? 0.5 * p_size * p_scale.x * pv_spaceScale.x : 0.0)");
        words.vector("p_color", 4);
        words.word("uint(p_stripIndex)");
        words.word("floatBitsToUint(p_stripCoordinate)");
        words.word("floatBitsToUint(clamp(p_age / max(p_lifetime, 1e-6), 0.0, 1.0))");
        words.word("uint(" + light + ")");
        for (int i = 0; custom && i < 4; i++) {
            words.vector("p_customData" + i, 4);
        }
        if (ribbon.section() != null) {
            words.vector("pv_facing", 3);
            words.word("floatBitsToUint(pv_twist)");
        }
        return "    vec3 pv_center = (pv_toCamera * vec4(p_position, 1.0)).xyz;\n" + words;
    }

    private static final Map<String, String> CHANNELS = Map.of(
            "random", "pv_unit(pv_hash(pv_strip(pv_n) ^ pv_hash(PV_SEED)))",
            "t", "pv_life(pv_n)",
            "emitter_t", "pv_objectT",
            "emitter_age", "pv_objectAge",
            "emitter_position", "pv_objectPosition",
            "emitter_velocity", "pv_objectVelocity / 20.0",
            "point_t", "vec2(float(pv_n - pv_first), float(pv_n + 1 - pv_first)) / float(max(pv_last - pv_first, 1))",
            "point_life", "vec2(pv_life(pv_n), pv_life(pv_n + 1))");

    /**
     * Hands the way the first point of a ribbon faces on from one to the next. One invocation goes along a whole ribbon.
     * Wang et al., Computation of Rotation Minimizing Frames, 2008: two reflections for each step.
     */
    public static String carryProgram(CompiledVFX.Ribbon ribbon, boolean custom) {
        int words = pointWords(ribbon, custom);
        return "#version 430\nlayout(local_size_x = " + KernelInterface.GROUP_SIZE + ") in;\n#define PV_POINT " + words + "\n#define PV_SECTION " + (words - SECTION_WORDS) + "\n"
                + POINT_BUFFER.formatted("") + POINT + ALONG + """
                vec3 pv_mirrored(vec3 v, vec3 across) {
                    float l = dot(across, across);
                    return l < 1e-14 ? v : v - across * (2.0 * dot(across, v) / l);
                }
                void main() {
                    int k = int(gl_GlobalInvocationID.x);
                    pv_count = int(pv_drawArguments[1]);
                    if (k >= pv_count) return;
                    pv_ribbon = pv_strip(k);
                    if (pv_same(k - 1)) return;
                    vec3 along = pv_along(k);
                    vec3 facing = vec3(pv_word(k, PV_SECTION), pv_word(k, PV_SECTION + 1), pv_word(k, PV_SECTION + 2));
                    facing -= along * dot(facing, along);
                    if (dot(facing, facing) < 1e-8) facing = cross(along, abs(along.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0));
                    facing = normalize(facing);
                    for (;; k++) {
                        for (int i = 0; i < 3; i++) pv_points[k * PV_POINT + PV_SECTION + i] = floatBitsToUint(facing[i]);
                        if (!pv_same(k + 1)) break;
                        vec3 way = pv_place(k + 1) - pv_place(k), next = pv_along(k + 1);
                        facing = pv_mirrored(pv_mirrored(facing, way), next - pv_mirrored(along, way));
                        facing = normalize(facing - next * dot(facing, next));
                        along = next;
                    }
                }
                """;
    }

    /** @param index of the system in its graph */
    public static String segmentProgram(int index, CompiledVFX.Output output, OutputGlsl.Variant variant) {
        long channels = variant.channels();
        var ribbon = output.ribbon();
        var sb = new StringBuilder("#version 430\nlayout(local_size_x = ").append(KernelInterface.GROUP_SIZE).append(") in;\n")
                .append("#moj_import <").append(KernelInterface.COMMON).append(">\n")
                .append(KernelInterface.systemSeed(index))
                .append(KernelInterface.STEP.declare("PV_Step", KernelInterface.STEP_BINDING))
                .append(KernelInterface.VIEW.declare("PV_View", KernelInterface.VIEW_BINDING));
        int words = pointWords(ribbon, variant.custom());
        sb.append("#define PV_POINT ").append(words).append("\n").append(POINT_BUFFER.formatted("readonly ")).append(POINT).append(SEGMENTS);
        if (ribbon.section() == null) sb.append(BAND);
        else sb.append("#define PV_SECTION ").append(words - SECTION_WORDS).append("\n").append(ALONG).append(SECTIONS);
        sb.append(REACH);
        if (channels != 0) sb.append("layout(std430, binding = 5) writeonly buffer PV_Records { vec4 pv_records[]; };\n");
        if (variant.custom()) sb.append("layout(std430, binding = 6) writeonly buffer PV_CustomRecords { vec4 pv_customRecords[]; };\n");
        sb.append("""
                void main() {
                    int pv_n = int(gl_GlobalInvocationID.x);
                    pv_count = int(pv_drawArguments[1]);
                    if (pv_n >= pv_count) return;
                    pv_ribbon = pv_strip(pv_n);
                    int pv_first = pv_n, pv_last = pv_n;
                """);
        boolean ends = ribbon.texture().equals(RibbonOutputContext.STRETCH) || ribbon.texture().equals(RibbonOutputContext.PER_SEGMENT)
                || (channels & PhotonGpuChannels.byId("addition_gpu_data.point_t").bit()) != 0;
        if (ends) sb.append("    pv_ends(pv_n, pv_first, pv_last);\n");
        String coordinate = switch (ribbon.texture()) {
            case RibbonOutputContext.PER_SEGMENT -> "float(k - pv_first)";
            case RibbonOutputContext.OVER_LIFE -> "pv_life(k)";
            case RibbonOutputContext.BY_COORDINATE -> "pv_word(k, 9)";
            default -> "float(k - pv_first) / float(max(pv_last - pv_first, 1))";
        };
        sb.append("    bool pv_joined = pv_same(pv_n + 1);\n");
        sb.append(ribbon.section() == null ? BAND_SEGMENT.formatted(coordinate) : sectionSegment(ribbon.section(), coordinate));
        if (channels != 0) records(sb, channels);
        if (variant.custom()) {
            sb.append("""
                        for (int i = 0; i < 4; i++) {
                            int at = 12 + i * 4;
                            pv_customRecords[pv_n * 4 + i] = vec4(pv_word(pv_n, at), pv_word(pv_n, at + 1), pv_word(pv_n, at + 2), pv_word(pv_n, at + 3));
                        }
                    """);
        }
        return sb.append("}\n").toString();
    }

    private static final String BAND_SEGMENT = """
                for (int i = 0; i < 4; i++) {
                    int k = pv_n + i - 1;
                    // a point past an end is the end again, and past the last one there is no segment
                    if (!pv_same(k)) k = i == 0 ? pv_n : i == 3 && pv_joined ? pv_n + 1 : pv_n;
                    int to = (pv_n * 4 + i) * 3;
                    pv_texels[to] = vec4(pv_place(k), pv_joined ? pv_word(k, 3) : 0.0);
                    pv_texels[to + 1] = vec4(pv_word(k, 4), pv_word(k, 5), pv_word(k, 6), pv_word(k, 7));
                    vec2 sides = pv_joined && (i == 1 || i == 2) ? pv_reach(k) : vec2(1.0);
                    pv_texels[to + 2] = vec4(%s, sides, 1.0);
                }
                pv_segments[pv_n * 4] = uint(pv_n * 4 + 1);
                pv_segments[pv_n * 4 + 1] = pv_points[pv_n * PV_POINT + 11];
                pv_segments[pv_n * 4 + 2] = 0u;
                pv_segments[pv_n * 4 + 3] = floatBitsToUint(1.0);
            """;

    /**
     * Each point finds its own way to lie, which can be far from that of the next where the ribbon passes the way it
     * faces. The far end is then turned by as many steps as bring it closest: it is the same section to the segment
     * after it, and this one does not wring itself out.
     */
    private static String sectionSegment(RibbonSection section, String coordinate) {
        return """
                    mat3 pv_from = pv_lie(pv_n);
                    for (int i = 0; i < 2; i++) {
                        int k = pv_joined ? pv_n + i : pv_n;
                        mat3 lie = pv_lie(k);
                        vec3 near = pv_from[0] - lie[2] * dot(pv_from[0], lie[2]);
                        float steps = i == 0 || dot(near, near) < 1e-8 ? 0.0 : round(atan(dot(near, lie[1]), dot(near, lie[0])) / %1$s);
                        lie = pv_turned(lie, steps * %1$s + pv_twistOf(k));
                        vec2 sides = %2$s;
                        int to = (pv_n * 2 + i) * 5;
                        pv_texels[to] = vec4(pv_place(k), pv_joined ? pv_word(k, 3) : 0.0);
                        pv_texels[to + 1] = vec4(lie[0], sides.x);
                        pv_texels[to + 2] = vec4(lie[1], sides.y);
                        pv_texels[to + 3] = vec4(pv_word(k, 4), pv_word(k, 5), pv_word(k, 6), pv_word(k, 7));
                        pv_texels[to + 4] = vec4(%3$s, 0.0, 0.0, 0.0);
                    }
                    pv_segments[pv_n * 2] = uint(pv_n * 2);
                    pv_segments[pv_n * 2 + 1] = pv_points[pv_n * PV_POINT + 11];
                """.formatted(Double.toString(section.step()), !section.tube() && section.count() == 1
                ? "!pv_joined ? vec2(1.0) : mod(steps, 2.0) == 0.0 ? pv_reach(k) : pv_reach(k).yx" : "vec2(1.0)", coordinate);
    }

    private static void records(StringBuilder sb, long channels) {
        int texels = PhotonGpuChannels.declaredSlotCount(Kind.TRAIL);
        for (int slot : PhotonGpuChannels.activeSlots(Kind.TRAIL, channels)) {
            sb.append("    vec4 pv_r").append(slot).append(" = vec4(0.0);\n");
        }
        for (var channel : PhotonGpuChannels.CHANNELS) {
            if ((channels & channel.bit() & PhotonGpuChannels.supportedMask(Kind.TRAIL)) == 0) continue;
            var value = CHANNELS.get(channel.id().substring(channel.id().lastIndexOf('.') + 1));
            if (value == null) continue;
            var at = PhotonGpuChannels.slotOf(Kind.TRAIL, channel);
            sb.append("    pv_r").append(at.slot()).append('.').append("xyzw", at.component(), at.component() + channel.floats())
                    .append(" = ").append(value).append(";\n");
        }
        for (int slot : PhotonGpuChannels.activeSlots(Kind.TRAIL, channels)) {
            sb.append("    pv_records[pv_n * ").append(texels).append(" + ").append(slot).append("] = pv_r").append(slot).append(";\n");
        }
    }

    private static final String POINT_BUFFER = """
            layout(std430, binding = 0) %sbuffer PV_Points { uint pv_points[]; };
            layout(std430, binding = 4) readonly buffer PV_DrawArguments { uint pv_drawArguments[]; };
            """;

    private static final String POINT = """
            int pv_count = 0;
            uint pv_ribbon = 0u;
            float pv_word(int k, int word) {
                return uintBitsToFloat(pv_points[k * PV_POINT + word]);
            }
            uint pv_strip(int k) {
                return pv_points[k * PV_POINT + 8];
            }
            float pv_life(int k) {
                return pv_word(k, 10);
            }
            vec3 pv_place(int k) {
                return vec3(pv_word(k, 0), pv_word(k, 1), pv_word(k, 2));
            }
            // whether there is a point k and it belongs to the ribbon at hand
            bool pv_same(int k) {
                return k >= 0 && k < pv_count && pv_strip(k) == pv_ribbon;
            }
            """;

    private static final String SEGMENTS = """
            layout(std430, binding = 3) writeonly buffer PV_Segments { uint pv_segments[]; };
            layout(std430, binding = 7) writeonly buffer PV_Texels { vec4 pv_texels[]; };
            // the first and the last point of the ribbon: they are sorted by it
            void pv_ends(int n, out int first, out int last) {
                int low = 0, high = n;
                while (low < high) {
                    int middle = (low + high) / 2;
                    if (pv_strip(middle) < pv_ribbon) low = middle + 1; else high = middle;
                }
                first = low;
                low = n;
                high = pv_count - 1;
                while (low < high) {
                    int middle = (low + high + 1) / 2;
                    if (pv_strip(middle) > pv_ribbon) high = middle - 1; else low = middle;
                }
                last = low;
            }
            """;

    private static final String BAND = """
            #define PV_ALIGN(next, view, own)
            // the way across the segment from k on, seen from the camera; nothing where there is none
            vec3 pv_side(int k) {
                if (!pv_same(k) || !pv_same(k + 1)) return vec3(0.0);
                vec3 s = cross(pv_place(k + 1) - pv_place(k), pv_place(k));
                float l = dot(s, s);
                return l > 1e-30 ? s / sqrt(l) : vec3(0.0);
            }
            vec3 pv_offset(int k) {
                vec3 before = pv_side(k - 1);
                vec3 after = pv_side(k);
                if (after == vec3(0.0)) after = before;
                if (before == vec3(0.0)) before = after;
                return (before + after) * 0.5 * pv_word(k, 3);
            }
            vec3 pv_away(int k) {
                return normalize(pv_place(k));
            }
            """;

    private static final String ALONG = """
            vec3 pv_along(int k) {
                vec3 here = pv_place(k);
                vec3 along = (pv_same(k + 1) ? pv_place(k + 1) : here) - (pv_same(k - 1) ? pv_place(k - 1) : here);
                // there and back again
                if (dot(along, along) < 1e-12 && pv_same(k + 1)) along = pv_place(k + 1) - here;
                return dot(along, along) < 1e-12 ? vec3(0.0, 1.0, 0.0) : normalize(along);
            }
            """;

    private static final String SECTIONS = """
            #define PV_ALIGN(next, view, own) if (dot(next, own) < 0.0) { next = -next; view = -view; }
            float pv_twistOf(int k) {
                return pv_word(k, PV_SECTION + 3);
            }
            // how the ribbon lies at k: across, the way it faces, along
            mat3 pv_lie(int k) {
                vec3 along = pv_along(k);
                vec3 facing = vec3(pv_word(k, PV_SECTION), pv_word(k, PV_SECTION + 1), pv_word(k, PV_SECTION + 2));
                if (dot(facing, facing) < 1e-12) facing = -pv_place(k);
                vec3 side = cross(facing / max(length(facing), 1e-6), along);
                if (dot(side, side) < 1e-6) side = cross(abs(along.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0), along);
                side = normalize(side);
                return mat3(side, cross(along, side), along);
            }
            mat3 pv_turned(mat3 lie, float angle) {
                float c = cos(angle), s = sin(angle);
                return mat3(lie[0] * c + lie[1] * s, lie[1] * c - lie[0] * s, lie[2]);
            }
            vec3 pv_offset(int k) {
                return pv_turned(pv_lie(k), pv_twistOf(k))[0] * pv_word(k, 3);
            }
            vec3 pv_away(int k) {
                return -pv_turned(pv_lie(k), pv_twistOf(k))[1];
            }
            """;

    private static final String REACH = """
            void pv_pull(inout float side, float numerator, float across) {
                float limit = side * across;
                if (across > 0.0 ? numerator > 0.0 && numerator < limit : numerator < 0.0 && numerator > limit) side = numerator / across;
            }
            // how far both sides of k reach before they cross those of the point next to it, on the inside of a tight turn
            vec2 pv_reach(int k) {
                vec2 sides = vec2(1.0);
                vec3 offset = pv_offset(k);
                float own = dot(offset, offset);
                for (int way = -1; way <= 1; way += 2) {
                    int other = k + way;
                    if (!pv_same(other)) continue;
                    vec3 d = (pv_place(other) - pv_place(k)) * float(way);
                    vec3 next = pv_offset(other);
                    vec3 view = pv_away(other);
                    PV_ALIGN(next, view, offset)
                    view += pv_away(k);
                    if (dot(cross(offset, d), view) <= 1e-5 * length(d) * length(offset) * length(view)) return vec2(0.0);
                    float across = way > 0 ? dot(cross(offset, next), view) : dot(cross(next, offset), view);
                    if (across * across <= 1e-8 * own * dot(next, next) * dot(view, view)) continue;
                    float t = dot(cross(d, next), view);
                    pv_pull(sides.x, t, across);
                    pv_pull(sides.y, -t, across);
                }
                return sides;
            }
            """;
}
