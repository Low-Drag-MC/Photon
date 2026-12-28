package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

/** Decides how many particles are born in a step. Runs once per step, not per particle. */
@NodeAttribute(name = "vfx_spawn", group = "vfx_context", graphTypes = VFXGraph.class, priority = 100)
public class SpawnContext extends VFXContext {
    public static final String DURATION = "duration";
    public static final String LOOPS = "loops";
    public static final String DELAY_BEFORE = "delayBefore";
    public static final String DELAY_AFTER = "delayAfter";

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        flowOut(context);
        // below zero: for ever
        context.addInputPort(DURATION, TypeHandles.FLOAT).withDefaultValue(-1f);
        context.addInputPort(LOOPS, TypeHandles.INT).withDefaultValue(0);
        context.addInputPort(DELAY_BEFORE, TypeHandles.FLOAT).withDefaultValue(0f);
        context.addInputPort(DELAY_AFTER, TypeHandles.FLOAT).withDefaultValue(0f);
    }

    @Override
    public VFXStage stage() {
        return VFXStage.SPAWN;
    }

    @Override
    public boolean acceptsFlow(PortModel source) {
        return false;
    }
}
