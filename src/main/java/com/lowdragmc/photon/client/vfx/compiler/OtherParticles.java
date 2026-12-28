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
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The particles of another system of the graph, as its latest step left them. Who reads them steps after them, unless
 * the two read each other. A particle is found by its slot, a GLSL int that is below zero for none.
 */
public final class OtherParticles implements VFXData {
    private final VFXScope scope;
    final int system;
    private final VFXSpace space;
    private final int capacity;
    final Set<VFXAttribute> asked = new LinkedHashSet<>();
    /** Whether anyone looks for a particle it knew before. */
    boolean followed;
    // settled once every stage of every system is emitted
    AttributeLayout layout;
    /** Whether the other system has yet to take the step this one is in. */
    boolean late;

    OtherParticles(VFXScope scope, int system, VFXSpace space, int capacity) {
        this.scope = scope;
        this.system = system;
        this.space = space;
        this.capacity = capacity;
    }

    private String name() {
        return "pd_other" + system;
    }

    /** How many there are. */
    public ShaderExpr count() {
        return new ShaderExpr(name() + "_count()", GlslType.INT);
    }

    /** The slot of one of them, by its place among the living; going past the last starts over. */
    public ShaderExpr at(ShaderExpr index) {
        return new ShaderExpr(name() + "_at(" + index + ")", GlslType.INT);
    }

    /** Two numbers to know the particle in that slot by. They fit into any attribute. */
    public ShaderExpr handle(ShaderExpr slot) {
        asked.add(VFXAttributes.PARTICLE_ID);
        return new ShaderExpr(name() + "_handle(" + slot + ")", GlslType.VEC2);
    }

    /** The slot of the particle with that handle, as long as it lives. */
    public ShaderExpr find(ShaderExpr handle) {
        asked.add(VFXAttributes.PARTICLE_ID);
        followed = true;
        return new ShaderExpr(name() + "_find(" + handle + ")", GlslType.INT);
    }

    /** What the particle in that slot has for an attribute, in the space of the reading system. */
    public ShaderExpr read(VFXAttribute attribute, ShaderExpr slot) {
        asked.add(attribute.stored());
        var value = new ShaderExpr(name() + "_" + attribute.stored().name() + "(" + slot + ")"
                + (attribute.alias() == null ? "" : "." + attribute.alias().swizzle()), attribute.type());
        return space == VFXSpace.LOCAL ? scope.toSimulation(value, attribute.meaning(), VFXSpace.LOCAL)
                : scope.worldToSimulation(value, attribute.meaning());
    }

    @Override
    public int storages() {
        return 3;
    }

    @Override
    public String declare(Slots slots) {
        var sb = new StringBuilder("""
                layout(std430, binding = @0) readonly buffer @name_Attributes { uint @name_attributes[]; };
                layout(std430, binding = @1) readonly buffer @name_Lists { uint @name_lists[]; };
                layout(std430, binding = @2) readonly buffer @name_State { uint @name_state[]; };
                int @name_count() {
                    return int(@name_state[@alive]);
                }
                int @name_at(int index) {
                    uint n = @name_state[@alive];
                    if (n == 0u || index < 0) return -1;
                    return int(@name_lists[@capacityu * (1u + @name_state[@list]) + uint(index) % n] & 0xFFFFFFu);
                }
                """);
        if (asked.contains(VFXAttributes.PARTICLE_ID)) {
            sb.append("""
                    vec2 @name_handle(int slot) {
                        return slot < 0 ? vec2(-1.0) : vec2(float(slot), float(@name_attributes[@id] & 0x7FFFFFu));
                    }
                    int @name_find(vec2 handle) {
                        int slot = int(handle.x);
                        if (handle.x < 0.0 || slot >= @capacity) return -1;
                        uint id = @name_attributes[@id];
                        return id != 0xFFFFFFFFu && float(id & 0x7FFFFFu) == handle.y ? slot : -1;
                    }
                    """.replace("@id", layout.address("uint(slot)") + " + " + layout.offset(VFXAttributes.PARTICLE_ID) + "u"));
        }
        for (var attribute : asked) {
            sb.append(attribute.type().glsl()).append(" @name_").append(attribute.name()).append("(int slot) {\n");
            if (layout.has(attribute)) {
                sb.append("    if (slot < 0) return ").append(attribute.initial()).append(";\n    return ")
                        .append(layout.load("@name_attributes", layout.address("uint(slot)"), attribute))
                        .append(late && space == VFXSpace.WORLD && attribute.meaning() == Meaning.POSITION ? " + pv_shift" : "").append(";\n}\n");
            } else {
                sb.append("    return ").append(attribute.initial()).append(";\n}\n");
            }
        }
        return sb.toString().replace("@name", name()).replace("@0", "" + slots.storage()).replace("@1", "" + (slots.storage() + 1))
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
