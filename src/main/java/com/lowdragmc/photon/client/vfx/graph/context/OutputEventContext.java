package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import net.minecraft.util.Mth;

/** Tells listeners in code about what a Trigger fires, a few frames later: sounds, light, damage. */
@NodeAttribute(name = "vfx_output_event", group = "vfx_context", graphTypes = VFXGraph.class, priority = 60)
public class OutputEventContext extends VFXContext {
    public static final String NAME = "name";
    /** The most it passes on between two frames. */
    public static final String CAPACITY = "capacity";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(NAME, TypeHandles.STRING).withDefaultValue("OnOutput").build();
        context.addOption(CAPACITY, TypeHandles.INT).withDefaultValue(64).build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        flowIn(context);
    }

    @Override
    public VFXStage stage() {
        return VFXStage.OUTPUT;
    }

    @Override
    public boolean acceptsFlow(PortModel source) {
        return TriggerBlock.is(source.getNodeModel());
    }

    public String name() {
        return option(NAME, String.class, "").strip();
    }

    public int capacity() {
        return Mth.clamp(option(CAPACITY, Integer.class, 64), 1, 4096);
    }
}
