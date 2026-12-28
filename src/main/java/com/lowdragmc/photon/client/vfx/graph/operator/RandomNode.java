package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import java.util.List;

/** A random number between two, one for each particle or a new one every step. Two of these nodes never agree. */
@NodeAttribute(name = "vfx_random", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 8)
public class RandomNode extends VFXOperator {
    public static final String CHANGES = "changes";
    public static final String NEVER = "Never";
    public static final String EVERY_STEP = "Every Step";
    private static final String TYPE = "type";

    private GlslType type() {
        return AttributeOption.type(option(TYPE, String.class, "Float"));
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, TYPE, List.of("Float", "Vec2", "Vec3", "Vec4", "Int"));
        choice(context, CHANGES, List.of(NEVER, EVERY_STEP));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        var port = AttributeOption.portType(type());
        context.addInputPort("min", port).withDefaultValue(AttributeOption.all(type(), 0f));
        context.addInputPort("max", port).withDefaultValue(AttributeOption.all(type(), 1f));
        context.addOutputPort("value", port);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var type = type();
        boolean eachStep = EVERY_STEP.equals(option(CHANGES, String.class, NEVER));
        var by = new StringBuilder();
        for (int i = 0; i < Math.max(1, type.components()); i++) {
            by.append(i == 0 ? "" : ", ").append(eachStep ? vfx.randomEachStep(i) : vfx.random(i));
        }
        var min = ctx.input("min");
        var max = ctx.input("max");
        ctx.output("value", new ShaderExpr(type == GlslType.INT
                ? "(" + min + " + int(floor(" + by + " * float(" + max + " - " + min + " + 1))))"
                : "mix(" + min + ", " + max + ", " + (type == GlslType.FLOAT ? by : type.glsl() + "(" + by + ")") + ")", type));
    }
}
