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
import com.lowdragmc.photon.client.vfx.data.volume.VolumeData;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.shape.Placement;
import java.util.List;

/** Pushes particles the way a volume says where they are. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_vector_field", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 3)
public class VectorFieldBlock extends AbstractForceBlock {
    /** What there is beyond the volume. */
    public static final String BEYOND = "beyond";
    public static final String NOTHING = "Nothing";
    public static final String EDGE = "Edge";
    public static final String REPEAT = "Repeat";
    static final List<String> BEYONDS = List.of(NOTHING, EDGE, REPEAT);

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, FLOW, FLOWS);
        choice(context, BEYOND, BEYONDS);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("volume", VFXTypes.VOLUME).withDefaultValue(VolumeValue.defaultValue());
        number(context, "strength", 1f);
        flowPorts(context);
        Placement.ports(context);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var beyond = option(BEYOND, String.class, NOTHING);
        var volume = new VolumeData(vfx.object("volume"), REPEAT.equals(beyond));
        vfx.use(volume);
        var placement = Placement.read(ctx);
        var local = ctx.temp(GlslType.VEC3, placement.inside(vfx.fromSimulation(vfx.read(VFXAttributes.POSITION), Meaning.POSITION, space()).code()));
        if (NOTHING.equals(beyond)) ctx.line("if (pd_" + volume.name() + "Has(" + local + ")) {");
        push(ctx, vfx, ctx.temp(GlslType.VEC3, vfx.toSimulation(new ShaderExpr("(" + placement.outsideDirection("pd_" + volume.name() + "At(" + local + ").xyz")
                + " * " + ctx.input("strength") + ")", GlslType.VEC3), Meaning.DIRECTION, space()).code()).code());
        if (NOTHING.equals(beyond)) ctx.line("}");
    }
}
