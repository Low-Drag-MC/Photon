package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Change;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.grid.GridShape;
import java.util.Locale;

/**
 * The GLSL of emitters that are grids. One in local space sits about the middle of the effect. One in world space goes
 * along with the effect in whole cells, and what the cells hold stays where it is in the world: its corner and how many
 * cells it went in this step are kept with the state.
 */
final class GridGlsl {
    /** The numbers a grid keeps where spawners have theirs. */
    static final int CORNER = KernelInterface.BIRTH_SLOT + 1, WENT = CORNER + 3, SLOTS = WENT + 3;

    private GridGlsl() {
    }

    private static String number(float value) {
        return Float.toString(value).toLowerCase(Locale.ROOT);
    }

    static String constants(String prefix, GridShape grid) {
        return """
                const ivec3 @CELLS = ivec3(%d, %d, %d);
                const vec3 @CELL = vec3(%s, %s, %s);
                """.formatted(grid.x(), grid.y(), grid.z(), number(grid.cell(0)), number(grid.cell(1)), number(grid.cell(2)))
                .replace("@", prefix);
    }

    private static String half(GridShape grid) {
        return "vec3(" + number(grid.size().x / 2) + ", " + number(grid.size().y / 2) + ", " + number(grid.size().z / 2) + ")";
    }

    /** For the kernels of the grid itself. */
    static String own(GridShape grid, VFXSpace space) {
        return constants("PV_", grid) + """
                ivec3 pv_cellAt(uint slot) {
                    int n = int(slot);
                    return ivec3(n % PV_CELLS.x, n / PV_CELLS.x % PV_CELLS.y, n / (PV_CELLS.x * PV_CELLS.y));
                }
                vec3 pv_corner() {
                    return @corner;
                }
                vec3 pv_placeOf(ivec3 cell) {
                    return pv_corner() + (vec3(cell) + 0.5) * PV_CELL;
                }
                """.replace("@corner", space == VFXSpace.LOCAL ? "-" + half(grid) : kept(CORNER));
    }

    private static String kept(int slot) {
        return "vec3(pv_slots[" + slot + "], pv_slots[" + (slot + 1) + "], pv_slots[" + (slot + 2) + "])";
    }

    private static String keep(int slot, String value) {
        var sb = new StringBuilder();
        for (int i = 0; i < 3; i++) sb.append("    pv_slots[").append(slot + i).append("] = ").append(value).append('.').append("xyz".charAt(i)).append(";\n");
        return sb.toString();
    }

    /** All its cells are born in the first step. In the world, those that come in when it moves on are born then. */
    static String spawnEpilogue(GridShape grid, VFXSpace space) {
        return """
                    bool pv_begins = pv_steps == 0u;
                """ + (space == VFXSpace.LOCAL ? "" : """
                    vec3 pv_wanted = pv_localToWorld[3].xyz - @half;
                    vec3 pv_at = pv_begins ? pv_wanted : @corner + pv_shift;
                    vec3 pv_goes = pv_begins ? vec3(0.0) : round((pv_wanted - pv_at) / PV_CELL);
                    pv_at += pv_goes * PV_CELL;
                    pv_goes = clamp(pv_goes, vec3(-PV_CELLS), vec3(PV_CELLS));
                """.replace("@half", half(grid)).replace("@corner", kept(CORNER)) + keep(CORNER, "pv_at") + keep(WENT, "pv_goes")
                + "    pv_begins = pv_begins || pv_goes != vec3(0.0);\n") + """
                    uint pv_new = pv_begins ? PV_CAPACITY : 0u;
                    pv_dead = 0u;
                    pv_firstId = pv_nextId;
                    pv_nextId += pv_new;
                    pv_bursts = pv_new;
                    pv_spawned = pv_new;
                    pv_list ^= 1u;
                    pv_alive = PV_CAPACITY;
                    pv_initGroups = uvec4((pv_new + 63u) / 64u, 1u, 1u, pv_new);
                    pv_updateGroups = uvec4((PV_CAPACITY + 63u) / 64u, 1u, 1u, PV_CAPACITY);
                    pv_finished = pv_spawning == 0%s ? 1u : 0u;
                    pv_steps += 1u;
                """.formatted(grid.lasts() > 0 ? " || pv_time >= " + number(grid.lasts()) : "");
    }

    /** @param stride of the attributes; what they were before it moved on is in {@code pd_before} */
    static String initializePrologue(VFXSpace space, int stride) {
        return """
                    uint pv_n = gl_GlobalInvocationID.x;
                    if (pv_n >= pv_initGroups.w) return;
                    uint pv_slot = pv_n;
                    uint pv_at = pv_slot * %du;
                    float pv_share = 1.0;
                    pv_dt = pv_stepTime;
                    pv_object = pv_localToWorld;
                    ivec3 pv_cell = pv_cellAt(pv_slot);
                """.formatted(stride) + (space == VFXSpace.LOCAL ? "" : """
                    ivec3 pv_from = pv_cell + ivec3(%s);
                    if (pv_steps > 1u && all(greaterThanEqual(pv_from, ivec3(0))) && all(lessThan(pv_from, PV_CELLS))) {
                        uint pv_old = uint(pv_from.x + (pv_from.y + pv_from.z * PV_CELLS.y) * PV_CELLS.x) * %du;
                        for (uint i = 0u; i < %du; i++) pv_attributes[pv_at + i] = pd_before[pv_old + i];
                        pv_lists[PV_CAPACITY * (1u + (pv_list ^ 1u)) + pv_n] = pv_slot;
                        return;
                    }
                """.formatted(kept(WENT), stride, stride));
    }

    /**
     * For whoever looks into a grid, with names that start {@code @name}.
     *
     * @param corner of the box, in the space of the grid
     */
    static String geometry(GridShape grid, String corner) {
        return constants("@name_", grid) + """
                // where a place is, counted in cells from the corner
                vec3 @name_within(vec3 place) {
                    return clamp((place - @corner) / @name_CELL, vec3(-1e6), vec3(1e6));
                }
                bool @name_has(ivec3 cell) {
                    return all(greaterThanEqual(cell, ivec3(0))) && all(lessThan(cell, @name_CELLS));
                }
                // the slot of a cell, below zero for none
                int @name_cell(ivec3 cell, int border) {
                    if (border == 0) cell = clamp(cell, ivec3(0), @name_CELLS - 1);
                    else if (border == 1) cell -= @name_CELLS * ivec3(floor((vec3(cell) + 0.5) / vec3(@name_CELLS)));
                    else if (!@name_has(cell)) return -1;
                    return cell.x + (cell.y + cell.z * @name_CELLS.y) * @name_CELLS.x;
                }
                """.replace("@corner", corner);
    }

    /** For one that keeps it: what it is before the first step it finds out for itself. */
    static String cornerOf(GridShape grid, VFXSpace space, String state, boolean shifted) {
        if (space == VFXSpace.LOCAL) return "-" + half(grid);
        int at = KernelInterface.STATE_HEADER / 4 + CORNER;
        return "(" + state + "[" + KernelInterface.STEPS / 4 + "] == 0u ? pv_localToWorld[3].xyz - " + half(grid) + " : vec3(uintBitsToFloat("
                + state + "[" + at + "]), uintBitsToFloat(" + state + "[" + (at + 1) + "]), uintBitsToFloat(" + state + "[" + (at + 2) + "]))"
                + (shifted ? " + pv_shift" : "") + ")";
    }

    /** What a cell has, and nothing where there is none. */
    static String in(VFXAttribute attribute) {
        var stored = "@name_" + attribute.stored().name() + "(slot)" + (attribute.alias() == null ? "" : "." + attribute.alias().swizzle());
        return """
                @type @name_@attribute_in(ivec3 cell, int border) {
                    int slot = @name_cell(cell, border);
                    return slot < 0 ? @zero : @stored;
                }
                """.replace("@stored", stored).replace("@zero", zero(attribute.type())).replace("@type", attribute.type().glsl()).replace("@attribute", attribute.name());
    }

    private static String zero(GlslType type) {
        return type == GlslType.BOOL ? "false" : type.glsl() + "(0)";
    }

    /** Between the middles of the cells around a place. */
    static String smooth(GridShape grid, VFXAttribute attribute) {
        var steps = new StringBuilder();
        int bit = 0;
        for (int axis = 0; axis < 3; axis++) {
            if (!grid.spans(axis)) continue;
            steps.append("        cell[%d] += i >> %d & 1;\n        weight *= (i >> %d & 1) == 0 ? 1.0 - way[%d] : way[%d];\n".formatted(axis, bit, bit, axis, axis));
            bit++;
        }
        return """
                @type @name_@attribute_smooth(vec3 at, int border) {
                    vec3 low = floor(at - 0.5);
                    vec3 way = at - 0.5 - low;
                @flat    @type sum = @type(0.0);
                    for (int i = 0; i < @corners; i++) {
                        ivec3 cell = ivec3(low);
                        float weight = 1.0;
                @steps        sum += @name_@attribute_in(cell, border) * weight;
                    }
                    return sum;
                }
                """.replace("@flat", flat(grid)).replace("@corners", "" + (1 << bit)).replace("@steps", steps)
                .replace("@type", attribute.type().glsl()).replace("@attribute", attribute.name());
    }

    private static String flat(GridShape grid) {
        var sb = new StringBuilder();
        for (int axis = 0; axis < 3; axis++) {
            if (!grid.spans(axis)) sb.append("    low[").append(axis).append("] = floor(at[").append(axis).append("]);\n");
        }
        return sb.toString();
    }

    /** The same through four cells along each axis, which keeps edges; never past what the cells next to it have. */
    static String sharp(GridShape grid, VFXAttribute attribute) {
        var steps = new StringBuilder();
        int bit = 0;
        for (int axis = 0; axis < 3; axis++) {
            if (!grid.spans(axis)) continue;
            steps.append("        k = i >> %d & 3;\n        cell[%d] += k - 1;\n        weight *= weights[k][%d];\n        near = near && (k == 1 || k == 2);\n"
                    .formatted(bit * 2, axis, axis));
            bit++;
        }
        return """
                @type @name_@attribute_sharp(vec3 at, int border) {
                    vec3 low = floor(at - 0.5);
                    vec3 w = at - 0.5 - low;
                @flat    vec3 weights[4] = vec3[](w * (w * (1.0 - 0.5 * w) - 0.5), 1.0 + w * w * (1.5 * w - 2.5), w * (0.5 + w * (2.0 - 1.5 * w)), w * w * (0.5 * w - 0.5));
                    @type sum = @type(0.0), least = @type(1e30), most = @type(-1e30);
                    for (int i = 0; i < @corners; i++) {
                        ivec3 cell = ivec3(low);
                        float weight = 1.0;
                        bool near = true;
                        int k;
                @steps        @type value = @name_@attribute_in(cell, border);
                        sum += value * weight;
                        if (near) {
                            least = min(least, value);
                            most = max(most, value);
                        }
                    }
                    return clamp(sum, least, most);
                }
                """.replace("@flat", flat(grid)).replace("@corners", "" + (1 << bit * 2)).replace("@steps", steps)
                .replace("@type", attribute.type().glsl()).replace("@attribute", attribute.name());
    }

    static GlslType type(Change change, GlslType of) {
        return switch (change) {
            case GRADIENT, CURL -> GlslType.VEC3;
            case DIVERGENCE -> GlslType.FLOAT;
            case AVERAGE -> of;
        };
    }

    static boolean takes(Change change, GlslType type) {
        return switch (change) {
            case GRADIENT -> type == GlslType.FLOAT;
            case DIVERGENCE, CURL -> type == GlslType.VEC3;
            case AVERAGE -> type != GlslType.INT && type != GlslType.BOOL;
        };
    }

    static String change(GridShape grid, Change change, VFXAttribute attribute) {
        var sb = new StringBuilder(type(change, attribute.type()).glsl()).append(" @name_").append(attribute.name()).append('_')
                .append(change.name().toLowerCase(Locale.ROOT)).append("(ivec3 cell, int border) {\n");
        var axes = new String[]{"ivec3(1, 0, 0)", "ivec3(0, 1, 0)", "ivec3(0, 0, 1)"};
        var in = "@name_" + attribute.name() + "_in";
        var type = attribute.type().glsl();
        for (int axis = 0; axis < 3; axis++) {
            if (!grid.spans(axis)) {
                if (change != Change.AVERAGE) sb.append("    ").append(type).append(" d").append(axis).append(" = ").append(type).append("(0.0);\n");
                continue;
            }
            sb.append("    ").append(type).append(" d").append(axis).append(" = ");
            if (change == Change.AVERAGE) sb.append(in).append("(cell + %1$s, border) + ".formatted(axes[axis])).append(in).append("(cell - %1$s, border);\n".formatted(axes[axis]));
            else sb.append("(").append(in).append("(cell + %1$s, border) - ".formatted(axes[axis])).append(in)
                    .append("(cell - %s, border)) / (2.0 * @name_CELL[%d]);\n".formatted(axes[axis], axis));
        }
        sb.append("    return ").append(switch (change) {
            case GRADIENT -> "vec3(d0, d1, d2)";
            case DIVERGENCE -> "d0.x + d1.y + d2.z";
            case CURL -> "vec3(d1.z - d2.y, d2.x - d0.z, d0.y - d1.x)";
            case AVERAGE -> {
                var sum = new StringBuilder("(");
                for (int axis = 0; axis < 3; axis++) {
                    if (grid.spans(axis)) sum.append(sum.length() > 1 ? " + d" : "d").append(axis);
                }
                yield grid.axes() == 0 ? in + "(cell, border)" : sum.append(") / ").append(2 * grid.axes()).append(".0").toString();
            }
        }).append(";\n}\n");
        return sb.toString();
    }
}
