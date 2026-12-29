package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.BlendMode;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.GradientValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.Choices;
import com.lowdragmc.photon.client.vfx.graph.StripPlace;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;
import org.joml.Vector2f;

@UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
@NodeAttribute(name = "vfx_attribute_over_life", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class, priority = 9)
public class AttributeOverLifeBlock extends VFXBlock {
    public static final String ATTRIBUTE = "attribute";
    public static final String BY = "by";
    public static final String AGE = "Age";
    public static final String SPEED = "Speed";
    public static final String RANDOM = "Random";
    public static final String EFFECT_TIME = "Effect Time";
    public static final String ALONG_STRIP = "Along Strip";
    public static final String REPEAT = "repeat";
    public static final String SPEEDS = "speeds";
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
        if (attribute().meaning() != Meaning.PLAIN) spaceOption(context);
        choice(context, BY, List.of(AGE, EFFECT_TIME, ALONG_STRIP, SPEED, RANDOM, CUSTOM));
        switch (option(BY, String.class, AGE)) {
            case RANDOM -> perOption(context);
            case EFFECT_TIME -> flag(context, REPEAT, false);
            default -> { }
        }
    }

    private VFXAttribute attribute() {
        var attribute = VFXAttributes.byName(option(ATTRIBUTE, String.class, ATTRIBUTES.getFirst()));
        return attribute == null ? VFXAttributes.COLOR : attribute;
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (attribute() == VFXAttributes.COLOR) {
            context.addInputPort(GRADIENT, RenderTypeGraphTypes.GRADIENT).withDefaultValue(new GradientValue(new GradientColor(0xFFFFFFFF, 0xFFFFFF), BlendMode.BLEND));
        } else {
            context.addInputPort(CURVE, RenderTypeGraphTypes.CURVE);
            context.addInputPort("from", portType(attribute())).withDefaultValue(AttributeOption.all(attribute().type(), 1f));
            context.addInputPort("to", portType(attribute())).withDefaultValue(AttributeOption.all(attribute().type(), 0f));
        }
        switch (option(BY, String.class, AGE)) {
            case CUSTOM -> context.addInputPort("sample", TypeHandles.FLOAT).withDefaultValue(0f);
            case EFFECT_TIME -> number(context, "duration", 1f);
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
            case ALONG_STRIP -> StripPlace.of(ctx, vfx).along().code();
            case EFFECT_TIME -> {
                var share = vfx.system(SystemValue.TIME) + " / max(" + ctx.input("duration") + ", 1e-6)";
                yield option(REPEAT, Boolean.class, false) ? "fract(" + share + ")" : "clamp(" + share + ", 0.0, 1.0)";
            }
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
        Composition.write(ctx, vfx, attribute, option(Composition.OPTION, String.class, Composition.MULTIPLY), new ShaderExpr(value, attribute.type()), space());
    }
}
