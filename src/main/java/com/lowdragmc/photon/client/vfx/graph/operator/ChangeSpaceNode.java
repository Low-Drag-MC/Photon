package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.CameraData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.List;

@NodeAttribute(name = "vfx_change_space", group = "vfx_operator/vfx_system", graphTypes = VFXGraph.class, priority = 8)
public class ChangeSpaceNode extends VFXOperator {
    public static final String KIND = "kind";
    public static final String POSITION = "Position";
    public static final String DIRECTION = "Direction";
    public static final String TO = "to";
    /** As the camera sees it: x to the right, y up, z into the picture. */
    public static final String CAMERA = "Camera";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, KIND, List.of(POSITION, DIRECTION));
        spaceOption(context, SPACE, List.of(VFXSpace.LOCAL.id(), VFXSpace.WORLD.id(), CAMERA));
        choice(context, TO, List.of(VFXSpace.WORLD.id(), VFXSpace.LOCAL.id(), CAMERA));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        vector(context, "in", 0, 0, 0);
        context.addOutputPort("out", RenderTypeGraphTypes.VEC3);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var meaning = DIRECTION.equals(option(KIND, String.class, POSITION)) ? Meaning.DIRECTION : Meaning.POSITION;
        var from = option(SPACE, String.class, VFXSpace.LOCAL.id());
        var to = option(TO, String.class, VFXSpace.WORLD.id());
        var value = ctx.temp(GlslType.VEC3, ctx.input("in").code());
        if (from.equals(to)) {
            ctx.output("out", value);
            return;
        }
        var inside = from.equals(CAMERA) ? CameraData.fromView(vfx, value, meaning) : vfx.toSimulation(value, meaning, VFXSpace.of(from));
        ctx.output("out", to.equals(CAMERA) ? CameraData.toView(ctx, vfx, inside, meaning) : vfx.fromSimulation(inside, meaning, VFXSpace.of(to)));
    }
}
