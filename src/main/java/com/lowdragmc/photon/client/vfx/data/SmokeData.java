package com.lowdragmc.photon.client.vfx.data;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;

/**
 * The gas that a system of the same effect feeds, as its latest step left it. {@code pd_<name>Has} is whether there is
 * any at a place, {@code pd_<name>Velocity} how it moves there, {@code pd_<name>Smoke} its colour times density and
 * density, {@code pd_<name>Heat} its heat. Places and velocities along the world's axes.
 *
 * @param system its place among those of the effect
 */
public record SmokeData(int system) implements VFXData {

    public String name() {
        return "smoke" + system;
    }

    @Override
    public int uniforms() {
        return 1;
    }

    @Override
    public int textures() {
        return 2;
    }

    private Std140Layout block() {
        return new Std140Layout().add("pd_" + name() + "Cells", GlslType.MAT4).add("pd_" + name() + "World", GlslType.MAT4)
                .add("pd_" + name() + "Size", GlslType.VEC3).add("pd_" + name() + "There", GlslType.INT);
    }

    @Override
    public String declare(Slots slots) {
        return block().declare("PD_" + name(), slots.uniform()) + """
                #moj_import <photon:vfx/smoke.glsl>
                layout(binding = @flow) uniform sampler3D pd_@nameFlow;
                layout(binding = @gas) uniform sampler3D pd_@nameGas;
                vec3 pd_@nameCell(vec3 world) {
                    return (pd_@nameCells * vec4(world, 1.0)).xyz;
                }
                bool pd_@nameHas(vec3 world) {
                    if (pd_@nameThere == 0) return false;
                    vec3 at = pd_@nameCell(world);
                    return all(greaterThan(at, vec3(1.0))) && all(lessThan(at, pd_@nameSize - 1.0));
                }
                vec3 pd_@nameVelocity(vec3 world) {
                    if (!pd_@nameHas(world)) return vec3(0.0);
                    return mat3(pd_@nameWorld) * ps_velocityAt(pd_@nameFlow, pd_@nameCell(world), pd_@nameSize);
                }
                vec4 pd_@nameSmoke(vec3 world) {
                    return pd_@nameHas(world) ? textureLod(pd_@nameGas, pd_@nameCell(world) / pd_@nameSize, 0.0) : vec4(0.0);
                }
                float pd_@nameHeat(vec3 world) {
                    return pd_@nameHas(world) ? textureLod(pd_@nameFlow, pd_@nameCell(world) / pd_@nameSize, 0.0).w : 0.0;
                }
                """.replace("@flow", "" + slots.texture()).replace("@gas", "" + (slots.texture() + 1)).replace("@name", name());
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        var grid = context.instance().systems().get(system).smokes().stream().findFirst().map(SmokeGrid::shown).filter(SmokeGrid::isVisible).orElse(null);
        var block = block();
        kernel.uniform(slots.uniform(), commands.uniforms(block.size(), (buffer, base) -> {
            if (grid == null) return;
            var toWorld = grid.place().toWorld(context.localToWorld(), context.origin());
            block.put(buffer, base, "pd_" + name() + "Cells", VFXPose.inverse(toWorld).get(new float[16]));
            block.put(buffer, base, "pd_" + name() + "World", grid.place().velocityToWorld(context.localToWorld()).get(new float[16]));
            block.put(buffer, base, "pd_" + name() + "Size", grid.width, grid.height, grid.depth);
            block.putInts(buffer, base, "pd_" + name() + "There", 1);
        }));
        if (grid != null) kernel.volume(slots.texture(), grid.flow(), true).volume(slots.texture() + 1, grid.smoke(), true);
    }
}
