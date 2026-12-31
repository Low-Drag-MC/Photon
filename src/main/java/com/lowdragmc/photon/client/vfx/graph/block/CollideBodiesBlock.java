package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

@UseWithContext(UpdateContext.class)
public abstract class CollideBodiesBlock extends VFXBlock {
    protected abstract BodyData bodies();

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        Contact.options(this, context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        Contact.ports(this, context);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var bodies = bodies();
        vfx.use(bodies);
        Contact.sweep(this, ctx, vfx, (from, to, radius, rest) -> ctx.line("hit = pd_" + bodies.name() + "Sweep(" + from + ", " + to + ", " + radius
                + ", " + rest + ");"));
    }

    /** The collider objects of the effect that are not triggers. */
    @UseWithContext(UpdateContext.class)
    @NodeAttribute(name = "vfx_collide_colliders", group = "vfx_block/vfx_collision", graphTypes = VFXGraph.class, priority = 17)
    public static class Colliders extends CollideBodiesBlock {
        @Override
        protected BodyData bodies() {
            return BodyData.COLLIDERS;
        }
    }

    @UseWithContext(UpdateContext.class)
    @NodeAttribute(name = "vfx_collide_entities", group = "vfx_block/vfx_collision", graphTypes = VFXGraph.class, priority = 18)
    public static class Entities extends CollideBodiesBlock {
        @Override
        public void onDefineOptions(IOptionDefinitionContext context) {
            EntityOptions.define(context, this::choice);
            super.onDefineOptions(context);
        }

        @Override
        protected BodyData bodies() {
            return EntityOptions.read(getNodeModel());
        }
    }

    @UseWithContext(UpdateContext.class)
    @NodeAttribute(name = "vfx_collide_rigid", group = "vfx_block/vfx_collision", graphTypes = VFXGraph.class, priority = 19)
    public static class Rigid extends CollideBodiesBlock {
        @Override
        public void onDefineOptions(IOptionDefinitionContext context) {
            RigidBodyOptions.define(context);
            super.onDefineOptions(context);
        }

        @Override
        protected BodyData bodies() {
            return RigidBodyOptions.read(getNodeModel());
        }
    }
}
