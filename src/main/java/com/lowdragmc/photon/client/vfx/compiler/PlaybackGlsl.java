package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.cache.RowLayout;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Column;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import org.jetbrains.annotations.Nullable;

/**
 * The kernel that takes the place of a step where there is a simulation cache: it leaves the particles of a system as
 * they were between two frames of it.
 */
public final class PlaybackGlsl {
    public static final int CACHE = 3;
    public static final int MOMENT_BINDING = 3;

    public static final Std140Layout MOMENT = new Std140Layout()
            // the words the two frames begin at, and how many rows the first has
            .add("pv_from", GlslType.INT)
            .add("pv_to", GlslType.INT)
            .add("pv_rows", GlslType.INT)
            // the rows of the fullest frame
            .add("pv_most", GlslType.INT)
            // how far from the one to the other, as a share and in seconds
            .add("pv_share", GlslType.FLOAT)
            .add("pv_elapsed", GlslType.FLOAT)
            // those born less than that long ago are left out
            .add("pv_youngest", GlslType.FLOAT);

    private PlaybackGlsl() {
    }

    public static String program(CompiledVFX.ParticleSystem system, RowLayout rows) {
        var id = rows.column(VFXAttributes.PARTICLE_ID.name());
        // a loop has a particle in another slot when it begins again
        var who = id == null ? "pv_slot" : "pv_exact(uint(pv_from), pv_n, " + rows.offset(id) + "u)";
        var sb = new StringBuilder("#version 430\nlayout(local_size_x = ").append(KernelInterface.GROUP_SIZE).append(") in;\n")
                .append("#moj_import <").append(KernelInterface.COMMON).append(">\n")
                .append(KernelInterface.capacity(system.capacity()))
                .append(KernelInterface.STEP.declare("PV_Step", KernelInterface.STEP_BINDING))
                .append(MOMENT.declare("PV_Moment", MOMENT_BINDING))
                .append(KernelInterface.STATE_DECLARATION).append(KernelInterface.PARTICLE_BUFFERS)
                .append("const uint PV_FIRST = ").append(rows.rangeWords()).append("u, PV_ROW = ").append(rows.rowWords())
                .append("u, PV_EXACT = ").append(RowLayout.HEADER + rows.halfWords()).append("u;\n")
                .append("""
                        layout(std430, binding = 3) readonly buffer PV_Cache { uint pv_cache[]; };
                        float pv_half(uint frame, uint row, uint i) {
                            uint word = pv_cache[frame + PV_FIRST + row * PV_ROW + 2u + (i >> 1u)];
                            uint range = frame + i * 2u;
                            return uintBitsToFloat(pv_cache[range])
                                    + uintBitsToFloat(pv_cache[range + 1u]) * float((i & 1u) == 0u ? word & 0xFFFFu : word >> 16u);
                        }
                        uint pv_exact(uint frame, uint row, uint i) {
                            return pv_cache[frame + PV_FIRST + row * PV_ROW + PV_EXACT + i];
                        }
                        vec4 pv_between(vec4 a, vec4 b, float share) {
                            vec4 q = mix(a, dot(a, b) < 0.0 ? -b : b, share);
                            float l = length(q);
                            return l > 1e-6 ? q / l : a;
                        }
                        void main() {
                            uint pv_n = gl_GlobalInvocationID.x;
                            if (pv_n >= uint(pv_rows)) return;
                            uint pv_a = uint(pv_from), pv_b = uint(pv_to);
                            uint pv_slot = pv_cache[pv_a + PV_FIRST + pv_n * PV_ROW];
                            // the graph may have been given room for fewer since
                            if (pv_slot >= PV_CAPACITY) return;
                        @thinned
                            if (pv_half(pv_a, pv_n, 0u) + pv_elapsed < pv_youngest) return;
                            uint pv_next = pv_cache[pv_a + PV_FIRST + pv_n * PV_ROW + 1u];
                            bool pv_stays = pv_next != 0xFFFFFFFFu;
                        """.replace("@thinned", system.grid() != null ? "" : """
                            float pv_seen = pv_limit == 0u ? pv_detail : min(pv_detail, float(pv_limit - 1u) / float(pv_most));
                            if (pv_seen < 1.0 && pv_unit(pv_hash(@who)) >= pv_seen) return;
                        """.indent(4)).replace("@who", who));
        var layout = system.layout();
        for (var attribute : layout.attributes()) {
            var column = columnOf(rows, attribute);
            var variable = attribute.variable();
            sb.append("    ").append(attribute.type().glsl()).append(' ').append(variable).append(" = ")
                    .append(column == null ? attribute.initial() : value(rows, column, "pv_a", "pv_n")).append(";\n");
            if (column == null || attribute.type() == GlslType.INT || attribute.type() == GlslType.BOOL) continue;
            // the same value again has to come out as it is, which mix does not promise
            sb.append("    if (pv_stays) {\n        ").append(attribute.type().glsl()).append(" pv_then = ").append(value(rows, column, "pv_b", "pv_next"))
                    .append(";\n        if (").append(variable).append(" != pv_then")
                    // a flipbook that begins again does not run backwards to get there
                    .append(attribute == VFXAttributes.TEX_INDEX ? " && pv_then > p_texIndex - 1.0) " : ") ").append(variable).append(" = ")
                    .append(attribute.meaning() == Meaning.ROTATION ? "pv_between(" : "mix(").append(variable).append(", pv_then, pv_share);\n    }\n");
        }
        // it is gone by the next frame: until then it goes on as it did
        sb.append("    if (!pv_stays) {\n");
        if (layout.has(VFXAttributes.AGE)) {
            sb.append("        p_age += pv_elapsed;\n");
            if (layout.has(VFXAttributes.LIFETIME)) sb.append("        if (pv_elapsed > 0.0 && p_age >= p_lifetime) return;\n");
        }
        if (layout.has(VFXAttributes.POSITION) && columnOf(rows, VFXAttributes.VELOCITY) != null && layout.has(VFXAttributes.VELOCITY)) {
            sb.append("        p_position += p_velocity * pv_elapsed;\n");
        }
        sb.append("    }\n");
        if (system.space() == VFXSpace.WORLD) {
            sb.append("    mat4 pv_object = pv_localToWorld;\n");
            for (var attribute : layout.attributes()) {
                if (attribute.meaning() == Meaning.PLAIN) continue;
                sb.append("    ").append(attribute.variable()).append(" = ")
                        .append(KernelInterface.transformed(true, attribute.variable(), attribute.meaning())).append(";\n");
            }
        }
        sb.append("    uint pv_at = ").append(layout.address("pv_slot")).append(";\n");
        for (var attribute : layout.attributes()) {
            sb.append(QueueGlsl.indented(layout.store("pv_attributes", "pv_at", attribute, attribute.variable())));
        }
        return sb.append("    pv_lists[PV_CAPACITY * (1u + pv_list) + atomicAdd(pv_alive, 1u)] = pv_slot;\n}\n").toString();
    }

    @Nullable
    private static Column columnOf(RowLayout rows, VFXAttribute attribute) {
        var column = rows.column(attribute.name());
        return column != null && column.type() == attribute.type() ? column : null;
    }

    private static String value(RowLayout rows, Column column, String frame, String row) {
        int offset = rows.offset(column);
        var sb = new StringBuilder();
        for (int i = 0; i < column.components(); i++) {
            var at = "(" + frame + ", " + row + ", " + (offset + i) + "u)";
            if (i > 0) sb.append(", ");
            sb.append(switch (column.type()) {
                case INT -> "int(pv_exact" + at + ")";
                case BOOL -> "pv_exact" + at + " != 0u";
                default -> column.exact() ? "uintBitsToFloat(pv_exact" + at + ")" : "pv_half" + at;
            });
        }
        return column.components() == 1 ? sb.toString() : column.type().glsl() + "(" + sb + ")";
    }
}
