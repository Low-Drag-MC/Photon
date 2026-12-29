package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

/** The options run after the blocks. */
@NodeAttribute(name = "vfx_update", group = "vfx_context", graphTypes = VFXGraph.class, priority = 80)
public class UpdateContext extends VFXContext {
    public static final String MOVE = "move";
    public static final String TURN = "turn";
    public static final String AGE = "age";
    /** Dies once its age passes its lifetime, when the system gives particles one. */
    public static final String REAP = "reap";
    /** Within how many seconds after the end of the effect those are gone that would never end by themselves. */
    public static final String LEAVES = "leaves";
    public static final float USUALLY_LEAVES = 1.5f;
    /** Whether they shrink away one after the other, or stay as they are until that time is over: for those that have an end of their own drawn. */
    public static final String SHRINKS = "shrinks";

    public boolean does(String option) {
        return option(option, Boolean.class, true);
    }

    public float leaves() {
        return Math.max(option(LEAVES, Float.class, USUALLY_LEAVES), 0);
    }

    public int iterations() {
        return 1;
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(MOVE, TypeHandles.BOOL).withDefaultValue(true).build();
        context.addOption(TURN, TypeHandles.BOOL).withDefaultValue(true).build();
        context.addOption(AGE, TypeHandles.BOOL).withDefaultValue(true).build();
        context.addOption(REAP, TypeHandles.BOOL).withDefaultValue(true).build();
        context.addOption(LEAVES, TypeHandles.FLOAT).withDefaultValue(USUALLY_LEAVES).build();
        context.addOption(SHRINKS, TypeHandles.BOOL).withDefaultValue(true).build();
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
