package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import java.util.List;

/** Leaves particles out of one output, so that several can each show their own. */
@UseWithContext(OutputContext.class)
@NodeAttribute(name = "vfx_show", group = "vfx_block/vfx_output", graphTypes = VFXGraph.class, priority = 10)
public class ShowBlock extends VFXBlock {
    public static final String WHICH = "which";
    public static final String CONDITION = StayOnBlock.CONDITION;
    public static final String HELD = "Held";
    public static final String RELEASED = "Released";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, WHICH, List.of(CONDITION, HELD, RELEASED));
    }

    private String which() {
        return option(WHICH, String.class, CONDITION);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (which().equals(CONDITION)) context.addInputPort("condition", TypeHandles.BOOL).withDefaultValue(true);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        ctx.line("if (!(" + switch (which()) {
            case HELD -> vfx.read(VFXAttributes.SINCE_RELEASE) + " < 0.0";
            case RELEASED -> vfx.read(VFXAttributes.SINCE_RELEASE) + " >= 0.0";
            default -> ctx.input("condition").code();
        } + ")) {");
        vfx.hide();
        ctx.line("}");
    }
}
