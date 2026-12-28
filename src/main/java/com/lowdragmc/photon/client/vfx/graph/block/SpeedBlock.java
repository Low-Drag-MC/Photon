package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** Gives a particle a velocity of a random speed one way, with some spread to it. */
@UseWithContext({InitializeContext.class, UpdateContext.class})
@NodeAttribute(name = "vfx_speed", group = "vfx_block/vfx_velocity", graphTypes = VFXGraph.class, priority = 10)
public class SpeedBlock extends VFXBlock {
    public static final String MODE = "mode";
    /** The particle's {@code direction}: away from the shape it was placed on. */
    public static final String DIRECTION = "Direction";
    public static final String VECTOR = "Vector";
    public static final String RANDOM = "Random";
    public static final String AWAY = "Away From Point";
    public static final String AROUND = "Around Axis";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, MODE, List.of(DIRECTION, VECTOR, RANDOM, AWAY, AROUND));
        choice(context, Composition.OPTION, Composition.ALL);
        spaceOption(context);
    }

    private String mode() {
        return option(MODE, String.class, DIRECTION);
    }

    private String composition() {
        return option(Composition.OPTION, String.class, Composition.OVERWRITE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "min", 1f);
        number(context, "max", 1f);
        switch (mode()) {
            case VECTOR -> vector(context, "vector", 0, 1, 0);
            case AWAY -> vector(context, "center", 0, 0, 0);
            case AROUND -> {
                vector(context, "center", 0, 0, 0);
                vector(context, "axis", 0, 1, 0);
            }
            default -> { }
        }
        if (!RANDOM.equals(mode())) number(context, "spread", 0f);
        Composition.ports(context, composition());
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var way = switch (mode()) {
            case VECTOR -> direction(vfx, ctx.input("vector"));
            case RANDOM -> "pv_onSphere(" + vfx.random(0) + ", " + vfx.random(1) + ")";
            case AWAY -> vfx.read(VFXAttributes.POSITION) + " - " + point(vfx, ctx.input("center"));
            case AROUND -> "cross(" + direction(vfx, ctx.input("axis")) + ", " + vfx.read(VFXAttributes.POSITION) + " - "
                    + point(vfx, ctx.input("center")) + ")";
            default -> vfx.read(VFXAttributes.DIRECTION).code();
        };
        var direction = ctx.temp(GlslType.VEC3, "pv_direction(" + way + ")");
        if (!RANDOM.equals(mode())) {
            var spread = ctx.input("spread");
            ctx.line(direction + " = pv_cone(" + direction + ", " + spread + ", vec2(" + vfx.random(2) + ", " + vfx.random(3) + "));");
        }
        Composition.write(ctx, vfx, VFXAttributes.VELOCITY, composition(), "(" + direction + " * mix(" + ctx.input("min")
                + ", " + ctx.input("max") + ", " + vfx.random(4) + "))");
    }

    private ShaderExpr direction(VFXScope vfx, ShaderExpr given) {
        return vfx.toSimulation(given, Meaning.DIRECTION, space());
    }

    private ShaderExpr point(VFXScope vfx, ShaderExpr given) {
        return vfx.toSimulation(given, Meaning.POSITION, space());
    }
}
