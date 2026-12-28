package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import net.minecraft.util.Mth;

/**
 * Goes over every living particle again within the step, once all of them are through with what comes above: for
 * particles that react to each other, and for constraints that take several rounds. It only runs its blocks: moving,
 * aging and dying belong to the {@link UpdateContext} it follows.
 */
@NodeAttribute(name = "vfx_stage", group = "vfx_context", graphTypes = VFXGraph.class, priority = 78)
public class SimulationStageContext extends UpdateContext {
    public static final String ITERATIONS = "iterations";
    private static final int MOST_ITERATIONS = 32;

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(ITERATIONS, TypeHandles.INT).withDefaultValue(1).build();
    }

    @Override
    public boolean acceptsFlow(PortModel source) {
        return comesFrom(source, InitializeContext.class) || comesFrom(source, UpdateContext.class);
    }

    @Override
    public boolean does(String option) {
        return false;
    }

    @Override
    public int iterations() {
        return Mth.clamp(option(ITERATIONS, Integer.class, 1), 1, MOST_ITERATIONS);
    }
}
