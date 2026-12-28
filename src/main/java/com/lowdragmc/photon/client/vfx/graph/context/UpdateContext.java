package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

/** Moves every living particle on by one step. The options run after the blocks. */
@NodeAttribute(name = "vfx_update", group = "vfx_context", graphTypes = VFXGraph.class, priority = 80)
public class UpdateContext extends VFXContext {
    /** position += velocity * dt */
    public static final String MOVE = "move";
    /** angle += angularVelocity * dt */
    public static final String TURN = "turn";
    /** age += dt */
    public static final String AGE = "age";
    /** Dies once its age passes its lifetime, when the system gives particles one. */
    public static final String REAP = "reap";

    /** Whether it does one of the above. */
    public boolean does(String option) {
        return option(option, Boolean.class, true);
    }

    /** How many times in a step it goes over the particles. */
    public int iterations() {
        return 1;
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(MOVE, TypeHandles.BOOL).withDefaultValue(true).build();
        context.addOption(TURN, TypeHandles.BOOL).withDefaultValue(true).build();
        context.addOption(AGE, TypeHandles.BOOL).withDefaultValue(true).build();
        context.addOption(REAP, TypeHandles.BOOL).withDefaultValue(true).build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        flowIn(context);
        flowOut(context);
    }

    @Override
    public VFXStage stage() {
        return VFXStage.UPDATE;
    }

    @Override
    public boolean acceptsFlow(PortModel source) {
        return comesFrom(source, InitializeContext.class);
    }
}
