package com.lowdragmc.photon.client.vfx.compiler;

import static com.lowdragmc.photon.client.vfx.attribute.VFXAttributes.*;

import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels.Kind;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import java.util.List;
import java.util.Map;

/**
 * Ribbons on the GPU, for the trail variant of Photon's vertex shader. Three kernels: one lists the particles by the
 * ribbon they belong to and their place in it, to be sorted; the output's own turns each into a point; the last makes
 * a segment of every point and the one after it.
 *
 * <p>⚠️ MIRRORS the TRAIL_INSTANCE branch of {@code particle.glsl}, {@code TrailInstanceRenderer} and
 * {@code RibbonSides}.</p>
 */
public final class RibbonGlsl {
    static final List<VFXAttribute> READS = List.of(STRIP_INDEX, STRIP_POSITION, STRIP_COORDINATE);

    /** Point index, light, v at both sides. */
    static final int SEGMENT_WORDS = 4;
    /** Texels the vertex shader has for a segment: four points, the outer two for the way the band turns. */
    public static final int SEGMENT_TEXELS = 12;
    /** A point between the kernels: place, half the width, color, ribbon, coordinate, life, light. */
    private static final int POINT_WORDS = 12;
    private static final int CUSTOM_WORDS = 16;

    /** Storage of the last kernel, which has no particle to read. */
    public static final int POINTS = 0;
    public static final int TEXELS = 7;

    private RibbonGlsl() {
    }

    public static int pointWords(boolean custom) {
        return POINT_WORDS + (custom ? CUSTOM_WORDS : 0);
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

    // ---- which comes where -------------------------------------------------------------------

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

    // ---- a point for each particle -----------------------------------------------------------

    static String pointDeclarations() {
        return """
                layout(std430, binding = 3) writeonly buffer PV_Points { uint pv_points[]; };
                layout(std430, binding = 4) buffer PV_DrawArguments { uint pv_drawArguments[]; };
                """ + ORDER_BUFFER + """
                #define PV_COUNT pv_visible
                #define PV_SLOT(n) pv_order[n].z
                """;
    }

    static String point(String light, boolean custom) {
        var words = new OutputGlsl.Words("pv_points", pointWords(custom));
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
        return "    vec3 pv_center = (pv_toCamera * vec4(p_position, 1.0)).xyz;\n" + words;
    }

    // ---- a segment for each point ------------------------------------------------------------

    private static final Map<String, String> CHANNELS = Map.of(
            "random", "pv_unit(pv_hash(pv_strip(pv_n) ^ pv_hash(PV_SEED)))",
            "t", "pv_life(pv_n)",
            "emitter_t", "pv_objectT",
            "emitter_age", "pv_objectAge",
            "emitter_position", "pv_objectPosition",
            "emitter_velocity", "pv_objectVelocity / 20.0",
            "point_t", "vec2(float(pv_n - pv_first), float(pv_n + 1 - pv_first)) / float(max(pv_last - pv_first, 1))",
            "point_life", "vec2(pv_life(pv_n), pv_life(pv_n + 1))");

    /** @param index of the system in its graph */
    public static String segmentProgram(int index, CompiledVFX.Output output, OutputGlsl.Variant variant) {
        long channels = variant.channels();
        var ribbon = output.ribbon();
        var sb = new StringBuilder("#version 430\nlayout(local_size_x = ").append(KernelInterface.GROUP_SIZE).append(") in;\n")
                .append("#moj_import <").append(KernelInterface.COMMON).append(">\n")
                .append(KernelInterface.systemSeed(index))
                .append(KernelInterface.STEP.declare("PV_Step", KernelInterface.STEP_BINDING))
                .append(KernelInterface.VIEW.declare("PV_View", KernelInterface.VIEW_BINDING));
        sb.append("#define PV_POINT ").append(pointWords(variant.custom())).append("\n");
        sb.append(SEGMENTS);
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
        sb.append("""
                    bool pv_joined = pv_same(pv_n + 1);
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
                """.formatted(coordinate));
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

    private static final String SEGMENTS = """
            layout(std430, binding = 0) readonly buffer PV_Points { uint pv_points[]; };
            layout(std430, binding = 3) writeonly buffer PV_Segments { uint pv_segments[]; };
            layout(std430, binding = 4) readonly buffer PV_DrawArguments { uint pv_drawArguments[]; };
            layout(std430, binding = 7) writeonly buffer PV_Texels { vec4 pv_texels[]; };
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
                    vec3 view = normalize(pv_place(k)) + normalize(pv_place(other));
                    if (dot(cross(offset, d), view) <= 1e-5 * length(d) * length(offset) * length(view)) return vec2(0.0);
                    vec3 next = pv_offset(other);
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
