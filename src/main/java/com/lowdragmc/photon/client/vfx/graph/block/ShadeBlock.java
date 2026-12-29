package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** Darkens what faces away from the light, as the game does with creatures and blocks. A flat particle has no such light by itself. */
@UseWithContext({OutputContext.class, UpdateContext.class, InitializeContext.class})
@NodeAttribute(name = "vfx_shade", group = "vfx_block/vfx_output", graphTypes = VFXGraph.class, priority = 9)
public class ShadeBlock extends VFXBlock {
    public static final String LIKE = "like";
    public static final String CREATURES = "Creatures";
    public static final String BLOCKS = CollideBlocksBlock.BLOCKS;
    public static final String LIGHT = "One Light";
    public static final String FACES = "faces";
    public static final String FRONT = "Front";
    public static final String DIRECTION = "Direction";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, LIKE, List.of(CREATURES, BLOCKS, LIGHT));
        choice(context, FACES, List.of(FRONT, DIRECTION));
        if (like().equals(LIGHT)) spaceOption(context);
    }

    private String like() {
        return option(LIKE, String.class, CREATURES);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (like().equals(LIGHT)) {
            vector(context, "light", 0.4f, 1, 0.3f);
            number(context, "ambient", 0.35f);
        }
        number(context, "strength", 1f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var way = option(FACES, String.class, FRONT).equals(DIRECTION) ? vfx.read(VFXAttributes.DIRECTION)
                : ctx.temp(GlslType.VEC3, "pv_rotate(pv_unitTurn(" + vfx.read(VFXAttributes.ORIENTATION) + "), vec3(0.0, 0.0, 1.0))");
        var facing = ctx.temp(GlslType.VEC3, "pv_direction(" + vfx.simulationToWorld(way, Meaning.DIRECTION) + ")");
        var light = ctx.temp(GlslType.FLOAT, switch (like()) {
            // what the block faces of the game have, and in between what is between them
            case BLOCKS -> "dot(" + facing + " * " + facing + ", vec3(0.6, " + facing + ".y > 0.0 ? 1.0 : 0.5, 0.8))";
            case LIGHT -> "mix(max(dot(" + facing + ", pv_direction(" + vfx.simulationToWorld(vfx.toSimulation(ctx.input("light"), Meaning.DIRECTION, space()), Meaning.DIRECTION)
                    + ")), 0.0), 1.0, clamp(" + ctx.input("ambient") + ", 0.0, 1.0))";
            default -> "min(1.0, 0.4 + 0.6 * (max(0.0, dot(" + facing + ", normalize(vec3(0.2, 1.0, -0.7)))) + max(0.0, dot(" + facing + ", normalize(vec3(-0.2, 1.0, 0.7))))))";
        });
        vfx.read(VFXAttributes.COLOR);
        ctx.line(vfx.write(VFXAttributes.COLOR) + ".rgb *= mix(1.0, " + light + ", " + ctx.input("strength") + ");");
    }
}
