package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.GridChoices;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Leaves something for the cells of a grid where the particle is. They have it from their next step on. */
@UseWithContext({InitializeContext.class, UpdateContext.class})
@NodeAttribute(name = "vfx_add_to_grid", group = "vfx_block/vfx_grid", graphTypes = VFXGraph.class, priority = 10)
public class AddToGridBlock extends VFXBlock implements SystemReference {
    public static final String MODE = "mode";
    public static final String ADD = "Add";
    public static final String AVERAGE = "Average";
    public static final String PER_SECOND = "perSecond";

    private VFXAttribute attribute() {
        return AttributeOption.of(getNodeModel());
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(SYSTEM, TypeHandles.STRING).withDefaultValue("").build();
        AttributeOption.define(context, VFXAttributes.VELOCITY);
        choice(context, MODE, List.of(ADD, AVERAGE));
        choice(context, GridChoices.FILTER, List.of(GridChoices.SMOOTH, GridChoices.NEAREST));
        choice(context, GridChoices.BORDER, List.of(GridChoices.NOTHING, GridChoices.EDGE, GridChoices.REPEAT));
        flag(context, PER_SECOND, true);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        var type = attribute().type() == GlslType.BOOL ? GlslType.FLOAT : attribute().type();
        context.addInputPort("value", portType(type)).withDefaultValue(AttributeOption.all(type, 1f));
        number(context, "weight", 1f);
        context.addInputPort("position", RenderTypeGraphTypes.VEC3).withoutConfigurator();
    }

    @Override
    public String system() {
        return option(SYSTEM, String.class, "").strip();
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var attribute = attribute();
        var grid = vfx.target(system());
        if (grid == null) {
            ctx.error(Component.translatable("vfx.error.no_grid"));
            return;
        }
        if (attribute.type() == GlslType.BOOL || attribute.alias() != null) {
            ctx.error(Component.translatable("vfx.error.grid_takes", Component.translatable("vfx.attribute." + attribute.name())));
            return;
        }
        var place = ctx.isConnected("position") ? vfx.toSimulation(ctx.input("position"), Meaning.POSITION, space()) : vfx.read(VFXAttributes.POSITION);
        var value = vfx.toSimulation(ctx.input("value"), attribute.meaning(), space());
        boolean lasting = vfx.stage() == VFXStage.UPDATE && option(PER_SECOND, Boolean.class, true);
        ctx.line(grid.leave(attribute, AVERAGE.equals(option(MODE, String.class, ADD)), GridChoices.SMOOTH.equals(option(GridChoices.FILTER, String.class, GridChoices.SMOOTH)),
                GridChoices.border(option(GridChoices.BORDER, String.class, GridChoices.NOTHING)), place, value,
                ctx.input("weight") + (lasting ? " * " + vfx.deltaTime() : "")));
    }
}
