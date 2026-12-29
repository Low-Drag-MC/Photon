package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Border;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.grid.Deposits;
import com.lowdragmc.photon.client.vfx.grid.GridShape;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/** A grid that the particles of a kernel leave something in: see {@link Deposits}. */
public final class GridTarget implements VFXData {
    /** @param spread whether it goes to the cells around, each as much as it is near */
    private record Way(Deposits.Entry entry, boolean spread) {
        String function() {
            return entry.attribute().name() + (entry.average() ? "_average" : "_add") + (spread ? "_spread" : "");
        }
    }

    private final VFXScope scope;
    final int system;
    private final VFXSpace space;
    private final GridShape shape;
    final Deposits deposits;
    final Set<VFXAttribute> attributes = new LinkedHashSet<>();
    private final Set<Way> ways = new LinkedHashSet<>();
    /** Whether the grid has yet to take the step this one is in. */
    boolean late;

    GridTarget(VFXScope scope, int system, InitializeContext of, Deposits deposits) {
        this.scope = scope;
        this.system = system;
        this.space = of.space();
        this.shape = Objects.requireNonNull(of.grid());
        this.deposits = deposits;
    }

    private String name() {
        return "pd_into" + system;
    }

    private ShaderExpr there(ShaderExpr value, Meaning meaning) {
        return space == VFXSpace.LOCAL ? scope.simulationToObject(value, meaning) : scope.simulationToWorld(value, meaning);
    }

    /**
     * The statement that leaves {@code value} at {@code place}, both as the particle simulates them.
     *
     * @param weight how much of it; for an average, how much it counts
     */
    public String leave(VFXAttribute attribute, boolean average, boolean spread, Border border, ShaderExpr place, ShaderExpr value, String weight) {
        var way = new Way(new Deposits.Entry(attribute, average), spread);
        attributes.add(attribute);
        deposits.add(way.entry);
        ways.add(way);
        return name() + "_" + way.function() + "(" + name() + "_within(" + there(place, Meaning.POSITION) + "), "
                + there(value, attribute.meaning()) + ", " + weight + ", " + border.ordinal() + ");";
    }

    private boolean isKept() {
        return space == VFXSpace.WORLD;
    }

    @Override
    public boolean isLike(VFXData other) {
        return other instanceof GridTarget target && system == target.system && space == target.space && shape.equals(target.shape)
                && late == target.late && attributes.equals(target.attributes) && ways.equals(target.ways) && deposits.isLike(target.deposits);
    }

    @Override
    public int storages() {
        return isKept() ? 2 : 1;
    }

    @Override
    public String declare(Slots slots) {
        var sb = new StringBuilder("layout(std430, binding = @0) buffer @name_Deposits { uint @name_deposits[]; };\n");
        if (isKept()) sb.append("layout(std430, binding = @1) readonly buffer @name_State { uint @name_state[]; };\n");
        sb.append(GridGlsl.geometry(shape, GridGlsl.cornerOf(shape, space, name() + "_state", late))).append("""
                // MIRRORED IN vfx_receive.glsl
                void @name_add(uint at, float amount) {
                    if (!(abs(amount) < 1e9)) return;
                    float parts = amount * 1048576.0;
                    uint low, high;
                    if (abs(parts) < 2e9) {
                        int whole = int(round(parts));
                        low = uint(whole);
                        high = whole < 0 ? 0xFFFFFFFFu : 0u;
                    } else {
                        float over = floor(parts / 4294967296.0);
                        low = uint(parts - over * 4294967296.0);
                        high = uint(int(over));
                    }
                    if (low != 0u && atomicAdd(@name_deposits[at], low) > 0xFFFFFFFFu - low) high += 1u;
                    if (high != 0u) atomicAdd(@name_deposits[at + 1u], high);
                }
                """);
        for (var way : ways) sb.append(function(way));
        return sb.toString().replace("@name", name()).replace("@0", "" + slots.storage()).replace("@1", "" + (slots.storage() + 1));
    }

    private String function(Way way) {
        var entry = way.entry;
        var attribute = entry.attribute();
        var type = attribute.type();
        var adds = new StringBuilder();
        for (int i = 0; i < attribute.words(); i++) {
            var part = attribute.words() == 1 ? "value" : "value." + "xyzw".charAt(i);
            adds.append("        @name_add(to + ").append(i * 2).append("u, float(").append(part).append(") * share);\n");
        }
        if (entry.average()) adds.append("        @name_add(to + ").append(attribute.words() * 2).append("u, share);\n");
        var steps = new StringBuilder();
        int bit = 0;
        for (int axis = 0; axis < 3 && way.spread; axis++) {
            if (!shape.spans(axis)) continue;
            steps.append("        cell[%d] += i >> %d & 1;\n        share *= (i >> %d & 1) == 0 ? 1.0 - way[%d] : way[%d];\n".formatted(axis, bit, bit, axis, axis));
            bit++;
        }
        return """
                void @name_@function(vec3 at, @type value, float weight, int border) {
                    vec3 low = floor(at@half);
                    vec3 way = at@half - low;
                    for (int i = 0; i < @corners; i++) {
                        ivec3 cell = ivec3(low);
                        float share = weight;
                @steps        int slot = @name_cell(cell, border);
                        if (slot < 0) continue;
                        uint to = uint(slot) * @wordsu + @offsetu;
                @adds    }
                }
                """.replace("@function", way.function()).replace("@type", type.glsl()).replace("@half", way.spread ? half() : "")
                .replace("@corners", "" + (1 << bit)).replace("@steps", steps).replace("@words", "" + deposits.words())
                .replace("@offset", "" + deposits.offset(entry)).replace("@adds", adds);
    }

    /** From the middle of the first cell on, but for what is a single cell thick. */
    private String half() {
        return " - vec3(" + (shape.spans(0) ? 0.5 : 0) + ", " + (shape.spans(1) ? 0.5 : 0) + ", " + (shape.spans(2) ? 0.5 : 0) + ")";
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        var grid = context.instance().systems().get(system);
        kernel.storage(slots.storage(), deposits.buffer(grid, context.life(), commands).all(), GpuAccess.READ_WRITE);
        if (isKept()) kernel.storage(slots.storage() + 1, grid.state().all(), GpuAccess.READ);
    }
}
