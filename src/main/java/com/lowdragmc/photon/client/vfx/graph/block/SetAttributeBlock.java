package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.joml.Vector4f;

public abstract class SetAttributeBlock extends VFXBlock {
    public static final String RANDOM = "random";
    public static final String OFF = "Off";
    public static final String UNIFORM = "Uniform";
    public static final String PER_COMPONENT = "Per Component";
    private static final List<String> RANDOMS = List.of(OFF, UNIFORM, PER_COMPONENT);
    public static final String VALUE = "value";
    public static final String A = "a";
    public static final String B = "b";

    protected abstract VFXAttribute attribute();

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, Composition.OPTION, Composition.ALL);
        choice(context, RANDOM, RANDOMS);
        if (!OFF.equals(randomness())) perOption(context);
        if (attribute().meaning() != VFXAttribute.Meaning.PLAIN) spaceOption(context);
    }

    private String randomness() {
        return attribute().type() == GlslType.BOOL ? OFF : option(RANDOM, String.class, OFF);
    }

    @Override
    public Component getFieldDisplayName(String id) {
        return VALUE.equals(id) ? AttributeOption.nameOf(attribute()) : super.getFieldDisplayName(id);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        var attribute = attribute();
        if (OFF.equals(randomness())) {
            context.addInputPort(VALUE, portType(attribute)).withDefaultValue(defaultOf(attribute));
        } else {
            context.addInputPort(A, portType(attribute)).withDefaultValue(defaultOf(attribute));
            context.addInputPort(B, portType(attribute)).withDefaultValue(defaultOf(attribute));
        }
        Composition.ports(context, option(Composition.OPTION, String.class, Composition.OVERWRITE));
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var attribute = attribute();
        var type = attribute.type();
        ShaderExpr value;
        if (OFF.equals(randomness())) {
            value = ctx.input(VALUE);
        } else {
            int components = PER_COMPONENT.equals(randomness()) ? type.components() : 1;
            var by = new StringBuilder();
            for (int i = 0; i < components; i++) {
                by.append(i == 0 ? "" : ", ").append(vfx.random(i));
            }
            var a = ctx.input(A);
            var b = ctx.input(B);
            var way = ctx.temp(components == 1 ? GlslType.FLOAT : type, components == 1 ? by.toString()
                    : type.glsl() + "(" + by + ")");
            // whole numbers: both ends count
            value = type == GlslType.INT
                    ? new ShaderExpr("(" + a + " + int(floor(" + way + " * float(" + b + " - " + a + " + 1))))", type)
                    : new ShaderExpr("mix(" + a + ", " + b + ", " + way + ")", type);
        }
        var composition = option(Composition.OPTION, String.class, Composition.OVERWRITE);
        var given = vfx.toSimulation(value, Composition.meaning(attribute.meaning(), composition), space());
        Composition.write(ctx, vfx, attribute, composition,
                "(" + given + ")");
    }

    static Object defaultOf(VFXAttribute attribute) {
        if (attribute == VFXAttributes.COLOR) return new HDRColor(new Vector4f(1f), 1f);
        if (attribute == VFXAttributes.ORIENTATION) return new Vector4f(0f, 0f, 0f, 1f);
        float all = attribute == VFXAttributes.SCALE || attribute == VFXAttributes.ALPHA
                || attribute == VFXAttributes.LIFETIME || attribute == VFXAttributes.MASS ? 1f
                : attribute == VFXAttributes.SIZE ? 0.1f : attribute == VFXAttributes.LIGHT ? 15f : 0f;
        return AttributeOption.all(attribute.type(), all);
    }

    @UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
    @NodeAttribute(name = "vfx_set_position", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class)
    public static class Position extends SetAttributeBlock {
        @Override
        protected VFXAttribute attribute() {
            return VFXAttributes.POSITION;
        }
    }

    @UseWithContext({InitializeContext.class, UpdateContext.class})
    @NodeAttribute(name = "vfx_set_velocity", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class)
    public static class Velocity extends SetAttributeBlock {
        @Override
        protected VFXAttribute attribute() {
            return VFXAttributes.VELOCITY;
        }
    }

    @UseWithContext({InitializeContext.class, UpdateContext.class})
    @NodeAttribute(name = "vfx_set_lifetime", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class)
    public static class Lifetime extends SetAttributeBlock {
        @Override
        protected VFXAttribute attribute() {
            return VFXAttributes.LIFETIME;
        }
    }

    @UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
    @NodeAttribute(name = "vfx_set_color", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class)
    public static class Color extends SetAttributeBlock {
        @Override
        protected VFXAttribute attribute() {
            return VFXAttributes.COLOR;
        }
    }

    @UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
    @NodeAttribute(name = "vfx_set_alpha", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class)
    public static class Alpha extends SetAttributeBlock {
        @Override
        protected VFXAttribute attribute() {
            return VFXAttributes.ALPHA;
        }
    }

    @UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
    @NodeAttribute(name = "vfx_set_size", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class)
    public static class Size extends SetAttributeBlock {
        @Override
        protected VFXAttribute attribute() {
            return VFXAttributes.SIZE;
        }
    }

    @UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
    @NodeAttribute(name = "vfx_set_scale", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class)
    public static class Scale extends SetAttributeBlock {
        @Override
        protected VFXAttribute attribute() {
            return VFXAttributes.SCALE;
        }
    }

    @UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
    @NodeAttribute(name = "vfx_set_angle", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class)
    public static class Angle extends SetAttributeBlock {
        @Override
        protected VFXAttribute attribute() {
            return VFXAttributes.ANGLE;
        }
    }

    @UseWithContext({InitializeContext.class, UpdateContext.class})
    @NodeAttribute(name = "vfx_set_angular_velocity", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class)
    public static class AngularVelocity extends SetAttributeBlock {
        @Override
        protected VFXAttribute attribute() {
            return VFXAttributes.ANGULAR_VELOCITY;
        }
    }

    @UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
    @NodeAttribute(name = "vfx_set_attribute", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class, priority = 10)
    public static class Any extends SetAttributeBlock {
        @Override
        public void onDefineOptions(IOptionDefinitionContext context) {
            AttributeOption.define(context);
            super.onDefineOptions(context);
        }

        @Override
        protected VFXAttribute attribute() {
            return AttributeOption.of(getNodeModel());
        }
    }
}
