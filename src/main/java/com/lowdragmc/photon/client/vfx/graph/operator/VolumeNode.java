package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeData;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.shape.Placement;

/** What a volume has at a place: where the particle is when nothing is wired to it. */
@NodeAttribute(name = "vfx_volume", group = "vfx_operator/vfx_shapes", graphTypes = VFXGraph.class, priority = 7)
public class VolumeNode extends VFXOperator {
    public static final String REPEAT = "repeat";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(REPEAT, TypeHandles.BOOL).withDefaultValue(false).build();
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("volume", VFXTypes.VOLUME).withDefaultValue(VolumeValue.defaultValue());
        place(context, "position");
        Placement.ports(context);
        context.addOutputPort("value", RenderTypeGraphTypes.VEC4);
        context.addOutputPort("inside", TypeHandles.BOOL);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var volume = new VolumeData(vfx.object("volume"), option(REPEAT, Boolean.class, false));
        vfx.use(volume);
        var position = own(ctx, vfx, "position", space(SPACE));
        var local = ctx.temp(GlslType.VEC3, Placement.read(ctx).inside(position.code()));
        ctx.output("value", new ShaderExpr("pd_" + volume.name() + "At(" + local + ")", GlslType.VEC4));
        ctx.output("inside", new ShaderExpr("pd_" + volume.name() + "Has(" + local + ")", GlslType.BOOL));
    }
}
