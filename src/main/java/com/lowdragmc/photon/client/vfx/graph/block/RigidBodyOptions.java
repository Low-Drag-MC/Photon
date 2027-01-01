package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBodiesNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastWorldNode;
import java.util.stream.Stream;

/** What {@link EntityOptions} are for entities. One that has both of them has one range for both. */
public final class RigidBodyOptions {
    public static final String RIGID_BODIES = "Rigid Bodies";

    private RigidBodyOptions() {
    }

    public static void define(IOptionDefinitionContext context) {
        context.addOption(EntityOptions.RANGE, TypeHandles.FLOAT).withDefaultValue(16f).build();
    }

    public static BodyData read(AbstractNodeModel node) {
        return new BodyData(BodyData.Source.RIGID_BODIES, Math.clamp(VFXContext.optionOf(node, EntityOptions.RANGE, Float.class, 16f), 0f, 256f), true);
    }

    /** Whether a node does less than it says where there are no rigid bodies. Liquids and smoke only take them along. */
    public static boolean areIn(AbstractNodeModel node) {
        var made = VFXGraph.nodeOf(node);
        return made instanceof CollideBodiesBlock.Rigid || made instanceof RaycastBodiesNode.Rigid
                || VFXContext.optionOf(node, RaycastWorldNode.RIGID_BODIES, Boolean.class, false)
                || Stream.of(StirBlock.BY, TakeAlongBlock.BY).anyMatch(id -> RIGID_BODIES.equals(VFXContext.optionOf(node, id, String.class, "")));
    }
}
