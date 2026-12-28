package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

/** How old the particle is: in seconds, and as the share of its life that is over. */
@NodeAttribute(name = "vfx_age", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 9)
public class AgeNode extends VFXOperator {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addOutputPort("share", TypeHandles.FLOAT);
        context.addOutputPort("age", TypeHandles.FLOAT);
        context.addOutputPort("lifetime", TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var age = vfx.read(VFXAttributes.AGE);
        var lifetime = vfx.read(VFXAttributes.LIFETIME);
        ctx.output("share", new ShaderExpr("clamp(" + age + " / max(" + lifetime + ", 1e-6), 0.0, 1.0)", GlslType.FLOAT));
        ctx.output("age", age);
        ctx.output("lifetime", lifetime);
    }
}
