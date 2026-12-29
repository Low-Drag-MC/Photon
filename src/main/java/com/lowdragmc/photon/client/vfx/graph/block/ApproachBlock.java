package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Takes an attribute to a value over time. With 0 for that it is what makes a glow die down. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_approach", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class, priority = 8)
public class ApproachBlock extends VFXBlock {
    public static final String HOW = "how";
    public static final String SMOOTHLY = "Smoothly";
    public static final String STEADILY = "Steadily";
    public static final String OWN_WAY_DOWN = "ownWayDown";

    private VFXAttribute attribute() {
        return AttributeOption.of(getNodeModel());
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        AttributeOption.define(context, VFXAttributes.SIZE);
        choice(context, HOW, List.of(SMOOTHLY, STEADILY));
        flag(context, OWN_WAY_DOWN, false);
        if (attribute().meaning() != Meaning.PLAIN) spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("to", portType(attribute())).withDefaultValue(SetAttributeBlock.defaultOf(attribute()));
        number(context, "speed", 5f);
        if (option(OWN_WAY_DOWN, Boolean.class, false)) number(context, "speedDown", 1f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var attribute = attribute();
        if (attribute.type() == GlslType.INT || attribute.type() == GlslType.BOOL) {
            ctx.error(Component.translatable("vfx.error.no_steps_between"));
            return;
        }
        vfx.include("photon:vfx/approach.glsl");
        var to = vfx.toSimulation(ctx.input("to"), attribute.meaning(), space());
        var speed = ctx.temp(GlslType.FLOAT, ctx.input("speed").code());
        var down = option(OWN_WAY_DOWN, Boolean.class, false) ? ctx.input("speedDown") : speed;
        var how = STEADILY.equals(option(HOW, String.class, SMOOTHLY)) ? "Steadily" : "Smoothly";
        var turn = attribute.meaning() == Meaning.ROTATION ? "Turn" : "";
        ctx.line(vfx.write(attribute) + " = pv_approach" + turn + how + "(" + vfx.read(attribute) + ", " + to + ", max(vec2(" + speed + ", " + down
                + "), 0.0) * " + vfx.deltaTime() + ");");
    }
}
