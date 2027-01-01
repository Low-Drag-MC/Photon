package com.lowdragmc.photon.client.vfx.box;

import com.lowdragmc.photon.client.physics.RigidBodies;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.world.BlockData;
import java.util.ArrayList;
import java.util.List;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.FIRST_DATA_STORAGE;
import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.FIRST_DATA_UNIFORM;

/** What is in the way in a box, and what the kernels that work in it need of it. */
public record Obstacles(boolean blocks, List<BodyData> bodies) {
    public static Obstacles of(BoxSettings box) {
        var bodies = new ArrayList<BodyData>();
        float range = (float) Math.ceil(box.reach());
        if (box.bodies()) {
            bodies.add(BodyData.COLLIDERS);
            bodies.add(new BodyData(BodyData.Source.ENTITIES, range, true).of(box.limbs() ? BodyData.Parts.LIMBS : BodyData.Parts.WHOLE));
        }
        if (box.rigid() && RigidBodies.isSupported()) bodies.add(new BodyData(BodyData.Source.RIGID_BODIES, range, true));
        return new Obstacles(box.blocks(), bodies);
    }

    /** The same for kernels that serve boxes of any size. */
    private Obstacles named() {
        return new Obstacles(blocks, bodies.stream().map(body -> body.within(0)).toList());
    }

    /** @param all the blocks, too; the bodies alone are enough to know how fast each is */
    public List<CompiledVFX.Binding> data(boolean all) {
        var data = new ArrayList<VFXData>(bodies);
        if (all && blocks) data.add(BlockData.INSTANCE);
        var bindings = new ArrayList<CompiledVFX.Binding>();
        int storage = FIRST_DATA_STORAGE, uniform = FIRST_DATA_UNIFORM;
        for (var each : data) {
            bindings.add(new CompiledVFX.Binding(each, new VFXData.Slots(storage, uniform, 0)));
            storage += each.storages();
            uniform += each.uniforms();
        }
        return bindings;
    }

    /**
     * What is in the way is 0 for nothing, 1 for a wall, and from 2 on the number of a body. {@code ps_fromWorld} has
     * to be there, see {@link VFXBox#layout}.
     *
     * @see BodyData#MOST
     */
    public String declare(boolean all) {
        if (!equals(named())) return named().declare(all);
        var sb = new StringBuilder("#moj_import <photon:vfx/common.glsl>\n");
        for (var binding : data(all)) sb.append(binding.data().declare(binding.slots()));
        sb.append("int ps_bodyAt(vec3 world) {\n");
        for (int i = 0; i < bodies.size(); i++) {
            var name = "pd_" + bodies.get(i).name();
            sb.append("    for (int i = 0; i < ").append(name).append("Count; i++) if (").append(name).append("Holds(i, world)) return ")
                    .append(i * BodyData.MOST).append(" + i;\n");
        }
        sb.append("    return -1;\n}\n");
        each(sb, "float ps_solidDistance(int solid, vec3 world)", "1e9", (name, index) -> name + "Distance(" + index + ", world)");
        each(sb, "vec3 ps_solidVelocity(int solid, vec3 world)", "vec3(0.0)", (name, index) -> "mat3(ps_fromWorld) * pd_bodyVelocity(" + name + "[" + index + "], world)");
        if (all) sb.append("bool ps_isBlocked(vec3 world) {\n").append(blocks ? """
                    bool blocked = pd_insideBlock(world);
                    pd_blocksRequest();
                    return blocked;
                """ : "    return false;\n").append("}\n");
        return sb.toString();
    }

    private interface Of {
        String body(String name, String index);
    }

    /** A function that finds out something about the body that {@code solid} is. */
    private void each(StringBuilder sb, String signature, String fallback, Of value) {
        sb.append(signature).append(" {\n    int body = solid - 2;\n    if (body < 0) return ").append(fallback).append(";\n");
        for (int i = 0; i < bodies.size(); i++) {
            sb.append("    if (body < ").append((i + 1) * BodyData.MOST).append(") return ")
                    .append(value.body("pd_" + bodies.get(i).name(), "body - " + i * BodyData.MOST)).append(";\n");
        }
        sb.append("    return ").append(fallback).append(";\n}\n");
    }
}
