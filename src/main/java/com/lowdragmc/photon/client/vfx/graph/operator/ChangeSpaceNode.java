package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.List;

/** The same place or direction seen from another space. */
@NodeAttribute(name = "vfx_change_space", group = "vfx_operator/vfx_system", graphTypes = VFXGraph.class, priority = 8)
public class ChangeSpaceNode extends VFXOperator {
    private static final String KIND = "kind";
    private static final String POSITION = "Position";
    private static final String DIRECTION = "Direction";
    private static final String TO = "to";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, KIND, List.of(POSITION, DIRECTION));
        spaceOption(context, SPACE);
        choice(context, TO, List.of(VFXSpace.WORLD.id(), VFXSpace.LOCAL.id()));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        vector(context, "in", 0, 0, 0);
        context.addOutputPort("out", RenderTypeGraphTypes.VEC3);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var meaning = DIRECTION.equals(option(KIND, String.class, POSITION)) ? Meaning.DIRECTION : Meaning.POSITION;
        var from = space(SPACE);
        var to = VFXSpace.of(option(TO, String.class, VFXSpace.WORLD.id()));
        var value = ctx.input("in");
        ctx.output("out", from == to ? value : vfx.fromSimulation(vfx.toSimulation(value, meaning, from), meaning, to));
    }
}
