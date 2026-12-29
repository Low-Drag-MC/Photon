package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.vfx.attribute.AttributeLayout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.grid.GridShape;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * The particles of another system of the graph, as its latest step left them. Who reads them steps after them, unless
 * the two read each other. A particle is found by its slot, a GLSL int that is below zero for none.
 */
public class OtherParticles implements VFXData {
    private final VFXScope scope;
    final int system;
    final VFXSpace space;
    private final int capacity;
    private final int perStrip;
    @Nullable
    private final GridCells grid;
    final Set<VFXAttribute> asked = new LinkedHashSet<>();
    private boolean followed;
    // settled once every stage of every system is emitted
    AttributeLayout layout;
    /** Whether the other system has yet to take the step this one is in. */
    boolean late;

    OtherParticles(VFXScope scope, int system, InitializeContext of) {
        this(scope, system, of.space(), of.capacity(), of.perStrip(), of.grid());
    }

    OtherParticles(VFXScope scope, int system, VFXSpace space, int capacity, int perStrip, @Nullable GridShape grid) {
        this.perStrip = perStrip;
        this.grid = grid == null ? null : new GridCells(this, grid);
        this.scope = scope;
        this.system = system;
        this.space = space;
        this.capacity = capacity;
    }

    @Override
    public boolean isLike(VFXData other) {
        return other.getClass() == getClass() && other instanceof OtherParticles particles && system == particles.system && space == particles.space
                && capacity == particles.capacity && perStrip == particles.perStrip && asked.equals(particles.asked) && followed == particles.followed
                && late == particles.late && layout.equals(particles.layout)
                && Objects.equals(grid == null ? null : grid.shape(), particles.grid == null ? null : particles.grid.shape());
    }

    /** Null when it is none. */
    @Nullable
    public GridCells grid() {
        return grid;
    }

    /** How many of them are born together as a strip, 0 when they come one by one. */
    public int perStrip() {
        return perStrip;
    }

    /** Whether it looks for particles by their handles. */
    public boolean isFollowed() {
        return followed;
    }

    final String name() {
        return "pd_other" + system;
    }

    final int capacity() {
        return capacity;
    }

    /** Whether the positions still count from where the origin was before this step. */
    boolean isShifted() {
        return late;
    }

    /** The buffer with the attributes, and the first word there of the particle in {@code slot}. */
    String attributes() {
        return name() + "_attributes";
    }

    String address() {
        // a driver that works out that it is below zero turns it down, even where that is asked first
        return words().address("uint(max(slot, 0))");
    }

    /** How they are kept where this reads them. */
    AttributeLayout words() {
        return layout;
    }

    String corner() {
        return GridGlsl.cornerOf(grid.shape(), space, name() + "_state", isShifted());
    }

    /** {@code slot}, or below zero when its particle is gone, where that shows. */
    String found(String slot) {
        return slot;
    }

    /** What is bound, how many particles there are and the entry of one of them in the list: the slot in its lower bits. */
    String buffers() {
        return """
                layout(std430, binding = @0) readonly buffer @name_Attributes { uint @name_attributes[]; };
                layout(std430, binding = @1) readonly buffer @name_Lists { uint @name_lists[]; };
                layout(std430, binding = @2) readonly buffer @name_State { uint @name_state[]; };
                uint @name_number() {
                    return @name_state[@alive];
                }
                uint @name_entry(uint n) {
                    return @name_lists[@capacityu * (1u + @name_state[@list]) + n];
                }
                """;
    }

    public ShaderExpr count() {
        return new ShaderExpr(name() + "_count()", GlslType.INT);
    }

    /** The slot of one of them, by its place among the living; going past the last starts over. */
    public ShaderExpr at(ShaderExpr index) {
        return new ShaderExpr(name() + "_at(" + index + ")", GlslType.INT);
    }

    /** Slot and id as floats, so that any attribute can hold them. */
    public ShaderExpr handle(ShaderExpr slot) {
        asked.add(VFXAttributes.PARTICLE_ID);
        return new ShaderExpr(name() + "_handle(" + slot + ")", GlslType.VEC2);
    }

    public ShaderExpr find(ShaderExpr handle) {
        asked.add(VFXAttributes.PARTICLE_ID);
        followed = true;
        return new ShaderExpr(name() + "_find(" + handle + ")", GlslType.INT);
    }

    /** The slot of the one that set off the particle that asks. */
    public ShaderExpr source() {
        var by = scope.read(VFXAttributes.SOURCE);
        return new ShaderExpr("(" + by + ".z == " + system + ".0 ? " + find(new ShaderExpr(by + ".xy", GlslType.VEC2)) + " : -1)", GlslType.INT);
    }

    /** In the space of the reading system. */
    public ShaderExpr read(VFXAttribute attribute, ShaderExpr slot) {
        asked.add(attribute.stored());
        var value = new ShaderExpr(name() + "_" + attribute.stored().name() + "(" + slot + ")"
                + (attribute.alias() == null ? "" : "." + attribute.alias().swizzle()), attribute.type());
        return given(value, attribute.meaning());
    }

    /** A value of theirs for whoever reads it. */
    ShaderExpr given(ShaderExpr value, Meaning meaning) {
        return space == VFXSpace.LOCAL ? scope.objectToSimulation(value, meaning) : scope.worldToSimulation(value, meaning);
    }

    @Override
    public int storages() {
        return 3;
    }

    @Override
    public String declare(Slots slots) {
        var layout = words();
        var sb = new StringBuilder(buffers()).append("""
                int @name_count() {
                    return int(@name_number());
                }
                int @name_at(int index) {
                    uint n = @name_number();
                    if (n == 0u || index < 0) return -1;
                    int slot = int(@name_entry(uint(index) % n) & 0xFFFFFFu);
                    return @found;
                }
                """.replace("@found", found("slot")));
        if (asked.contains(VFXAttributes.PARTICLE_ID)) {
            sb.append("""
                    vec2 @name_handle(int slot) {
                        return slot < 0 ? vec2(-1.0) : vec2(float(slot), float(@words[@id] & 0x7FFFFFu));
                    }
                    int @name_find(vec2 handle) {
                        int slot = int(handle.x);
                        if (handle.x < 0.0 || slot >= @capacity) return -1;
                        uint id = @words[@id];
                        return id != 0xFFFFFFFFu && float(id & 0x7FFFFFu) == handle.y ? @found : -1;
                    }
                    """.replace("@id", address() + " + " + layout.offset(VFXAttributes.PARTICLE_ID) + "u").replace("@found", found("slot")));
        }
        for (var attribute : asked) {
            sb.append(attribute.type().glsl()).append(" @name_").append(attribute.name()).append("(int slot) {\n");
            if (layout.has(attribute)) {
                sb.append("    if (slot < 0) return ").append(attribute.initial()).append(";\n    return ")
                        .append(layout.load("@words", address(), attribute))
                        .append(isShifted() && space == VFXSpace.WORLD && attribute.meaning() == Meaning.POSITION ? " + pv_shift" : "").append(";\n}\n");
            } else {
                sb.append("    return ").append(attribute.initial()).append(";\n}\n");
            }
        }
        if (grid != null) sb.append(grid.declare(corner()));
        return sb.toString().replace("@words", attributes()).replace("@name", name()).replace("@0", "" + slots.storage()).replace("@1", "" + (slots.storage() + 1))
                .replace("@2", "" + (slots.storage() + 2)).replace("@capacity", "" + capacity)
                .replace("@alive", KernelInterface.ALIVE / 4 + "u").replace("@list", KernelInterface.LIST / 4 + "u");
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        var other = context.instance().systems().get(system);
        kernel.storage(slots.storage(), other.attributes().all(), GpuAccess.READ)
                .storage(slots.storage() + 1, other.lists().all(), GpuAccess.READ)
                .storage(slots.storage() + 2, other.state().all(), GpuAccess.READ);
    }
}
