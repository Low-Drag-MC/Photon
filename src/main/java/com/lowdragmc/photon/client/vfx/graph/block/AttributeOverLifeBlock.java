package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.Choices;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;
import org.joml.Vector2f;

/** Takes an attribute along a curve, or the colour along a gradient: with age, with speed, or anywhere at random. */
@UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
@NodeAttribute(name = "vfx_attribute_over_life", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class, priority = 9)
public class AttributeOverLifeBlock extends VFXBlock {
    public static final String ATTRIBUTE = "attribute";
    public static final String BY = "by";
    public static final String AGE = "Age";
    /** How fast it is, between the two speeds of {@link #SPEEDS}. */
    public static final String SPEED = "Speed";
    /** One place on the curve for each particle. */
    public static final String RANDOM = "Random";
    public static final String SPEEDS = "speeds";
    /** What the particle is sampled by instead: 0..1 at the {@code sample} input. */
    private static final String CUSTOM = "Custom";
    private static final String CURVE = "curve";
    private static final String GRADIENT = "gradient";
    private static final List<String> ATTRIBUTES = List.of("color", "alpha", "size", "scale", "velocity", "angle",
            "texIndex", "mass", "customData0", "customData1", "customData2", "customData3");

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        Choices.option(context, ATTRIBUTE, ATTRIBUTES, name -> "vfx.attribute." + name);
        choice(context, Composition.OPTION, List.of(Composition.MULTIPLY, Composition.OVERWRITE, Composition.ADD,
                Composition.BLEND));
        choice(context, BY, List.of(AGE, SPEED, RANDOM, CUSTOM));
    }

    private VFXAttribute attribute() {
        var attribute = VFXAttributes.byName(option(ATTRIBUTE, String.class, ATTRIBUTES.getFirst()));
        return attribute == null ? VFXAttributes.COLOR : attribute;
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (attribute() == VFXAttributes.COLOR) {
            context.addInputPort(GRADIENT, RenderTypeGraphTypes.GRADIENT);
        } else {
            context.addInputPort(CURVE, RenderTypeGraphTypes.CURVE);
            context.addInputPort("from", portType(attribute())).withDefaultValue(AttributeOption.all(attribute().type(), 1f));
            context.addInputPort("to", portType(attribute())).withDefaultValue(AttributeOption.all(attribute().type(), 0f));
        }
        switch (option(BY, String.class, AGE)) {
            case CUSTOM -> context.addInputPort("sample", TypeHandles.FLOAT).withDefaultValue(0f);
            case SPEED -> context.addInputPort(SPEEDS, RenderTypeGraphTypes.VEC2).withDefaultValue(new Vector2f(0, 10));
            default -> {
            }
        }
        Composition.ports(context, option(Composition.OPTION, String.class, Composition.MULTIPLY));
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var attribute = attribute();
        var at = ctx.temp(GlslType.FLOAT, switch (option(BY, String.class, AGE)) {
            case CUSTOM -> ctx.input("sample").code();
            case SPEED -> {
                var speeds = ctx.temp(GlslType.VEC2, ctx.input(SPEEDS).code());
                yield "clamp((length(" + vfx.read(VFXAttributes.VELOCITY) + ") - " + speeds + ".x) / max(" + speeds + ".y - "
                        + speeds + ".x, 1e-6), 0.0, 1.0)";
            }
            case RANDOM -> vfx.random(0).code();
            default -> "clamp(" + vfx.read(VFXAttributes.AGE) + " / max(" + vfx.read(VFXAttributes.LIFETIME) + ", 1e-6), 0.0, 1.0)";
        });
        String value;
        if (attribute == VFXAttributes.COLOR) {
            ctx.useGradient();
            value = "kg_sampleGradient(" + ctx.input(GRADIENT) + ", " + at + ")";
        } else {
            ctx.useCurve();
            value = "mix(" + ctx.input("from") + ", " + ctx.input("to") + ", kg_sampleCurve(" + ctx.input(CURVE) + ", "
                    + at + "))";
        }
        Composition.write(ctx, vfx, attribute, option(Composition.OPTION, String.class, Composition.MULTIPLY), value);
    }
}
