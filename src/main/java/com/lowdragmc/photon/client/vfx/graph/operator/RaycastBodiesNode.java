package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.RigidBodyOptions;

public abstract class RaycastBodiesNode extends RaycastNode {
    protected abstract BodyData bodies();

    @Override
    protected boolean moving() {
        return true;
    }

    @Override
    protected void cast(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr from, ShaderExpr to, ShaderExpr radius) {
        bodies(ctx, vfx, "hit", bodies(), from, to, radius);
    }

    @NodeAttribute(name = "vfx_raycast_entities", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 6)
    public static class Entities extends RaycastBodiesNode {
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

    /** The collider objects of the effect that are not triggers. */
    @NodeAttribute(name = "vfx_raycast_colliders", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 7)
    public static class Colliders extends RaycastBodiesNode {
        @Override
        protected BodyData bodies() {
            return BodyData.COLLIDERS;
        }
    }

    @NodeAttribute(name = "vfx_raycast_rigid", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 7)
    public static class Rigid extends RaycastBodiesNode {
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
