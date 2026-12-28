package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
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
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * A particle of another system of the graph and what it has for an attribute. Which one is said by its number among the
 * living, which changes as others die, or by a handle this node gave out before, which stays with it.
 */
@NodeAttribute(name = "vfx_other_particle", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 1)
public class OtherParticleNode extends VFXOperator {
    /** The name of the other system's Initialize. */
    public static final String SYSTEM = "system";
    public static final String BY = "by";
    public static final String INDEX = "Index";
    public static final String HANDLE = "Handle";

    private VFXAttribute attribute() {
        return AttributeOption.of(getNodeModel());
    }

    private boolean byHandle() {
        return HANDLE.equals(option(BY, String.class, INDEX));
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(SYSTEM, TypeHandles.STRING).withDefaultValue("").build();
        choice(context, BY, List.of(INDEX, HANDLE));
        AttributeOption.define(context);
        if (attribute().meaning() != Meaning.PLAIN) spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (byHandle()) {
            context.addInputPort("handle", RenderTypeGraphTypes.VEC2).withoutConfigurator();
        } else {
            context.addInputPort("index", TypeHandles.INT).withDefaultValue(0);
        }
        context.addOutputPort("value", AttributeOption.portType(attribute().type()));
        context.addOutputPort("exists", TypeHandles.BOOL);
        context.addOutputPort("handle", RenderTypeGraphTypes.VEC2);
        context.addOutputPort("count", TypeHandles.INT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var other = vfx.other(option(SYSTEM, String.class, "").strip());
        if (other == null) {
            ctx.error(Component.translatable("vfx.error.no_system"));
            ctx.output("value", ctx.unavailable(attribute().type()));
            ctx.output("exists", ctx.unavailable(GlslType.BOOL));
            ctx.output("handle", ctx.unavailable(GlslType.VEC2));
            ctx.output("count", ctx.unavailable(GlslType.INT));
            return;
        }
        var slot = ctx.temp(GlslType.INT, (byHandle() ? other.find(ctx.input("handle")) : other.at(ctx.input("index"))).code());
        ctx.output("value", vfx.fromSimulation(other.read(attribute(), slot), attribute().meaning(), space(SPACE)));
        ctx.output("exists", new ShaderExpr("(" + slot + " >= 0)", GlslType.BOOL));
        ctx.output("handle", other.handle(slot));
        ctx.output("count", other.count());
    }
}
