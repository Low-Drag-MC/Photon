package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.data.StripData.Link;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import java.util.List;
import net.minecraft.network.chat.Component;

@NodeAttribute(name = "vfx_strip_particle", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 2)
public class StripParticleNode extends VFXOperator {
    public static final String WHICH = "which";
    public static final String PREVIOUS = "Previous";
    public static final String NEXT = "Next";
    public static final String FIRST = "First";
    public static final String LAST = "Last";

    private VFXAttribute attribute() {
        return AttributeOption.of(getNodeModel());
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, WHICH, List.of(PREVIOUS, NEXT, FIRST, LAST));
        AttributeOption.define(context);
        if (attribute().meaning() != Meaning.PLAIN) spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addOutputPort("value", AttributeOption.portType(attribute().type()));
        context.addOutputPort("exists", TypeHandles.BOOL);
        context.addOutputPort("place", TypeHandles.INT);
        context.addOutputPort("count", TypeHandles.INT);
        context.addOutputPort("along", TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        if (vfx.stage() == VFXStage.SPAWN || vfx.stage() == VFXStage.INITIALIZE) {
            ctx.error(Component.translatable("vfx.error.no_strip"));
            ctx.output("value", ctx.unavailable(attribute().type()));
            ctx.output("exists", ctx.unavailable(GlslType.BOOL));
            ctx.output("place", ctx.unavailable(GlslType.INT));
            ctx.output("count", ctx.unavailable(GlslType.INT));
            ctx.output("along", ctx.unavailable(GlslType.FLOAT));
            return;
        }
        var strips = vfx.strips();
        var particles = vfx.own();
        var self = new ShaderExpr("int(pv_slot)", GlslType.INT);
        var link = switch (option(WHICH, String.class, PREVIOUS)) {
            case NEXT -> Link.NEXT;
            case FIRST -> Link.FIRST;
            case LAST -> Link.LAST;
            default -> Link.PREVIOUS;
        };
        var slot = ctx.temp(GlslType.INT, particles.living(strips.link(self, link)).code());
        var value = ctx.temp(attribute().type(), slot + " < 0 ? " + vfx.read(attribute()) + " : " + particles.read(attribute(), slot));
        var place = ctx.temp(GlslType.INT, "max(" + strips.link(self, Link.PLACE) + ", 0)");
        var count = ctx.temp(GlslType.INT, "max(" + strips.link(self, Link.COUNT) + ", 1)");
        ctx.output("value", vfx.fromSimulation(value, attribute().meaning(), space(SPACE)));
        ctx.output("exists", new ShaderExpr("(" + slot + " >= 0)", GlslType.BOOL));
        ctx.output("place", place);
        ctx.output("count", count);
        ctx.output("along", new ShaderExpr("(float(" + place + ") / float(max(" + count + " - 1, 1)))", GlslType.FLOAT));
    }
}
