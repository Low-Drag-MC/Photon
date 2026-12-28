package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import java.util.List;
import net.minecraft.util.Mth;

/** Sets up new particles, and is what a particle system is known by: how many it holds and where it simulates. */
@NodeAttribute(name = "vfx_initialize", group = "vfx_context", graphTypes = VFXGraph.class, priority = 90)
public class InitializeContext extends VFXContext {
    /** What other systems of the graph call this one; see {@code OtherParticleNode}. */
    public static final String NAME = "name";
    public static final String CAPACITY = "capacity";
    public static final String SPACE = "space";
    /** What the 65535 work groups of one dispatch reach, rounded. */
    public static final int MAX_CAPACITY = 4_000_000;

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(NAME, TypeHandles.STRING).withDefaultValue("").build();
        context.addOption(CAPACITY, TypeHandles.INT).withDefaultValue(1024).build();
        choices.add(context, SPACE, VFXSpace.IDS, VFXSpace::label);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        flowIn(context);
        flowOut(context);
    }

    @Override
    public VFXStage stage() {
        return VFXStage.INITIALIZE;
    }

    @Override
    public boolean acceptsFlow(PortModel source) {
        return comesFrom(source, SpawnContext.class) || comesFrom(source, EventContext.class)
                || TriggerBlock.is(source.getNodeModel());
    }

    public String name() {
        return option(NAME, String.class, "").strip();
    }

    public int capacity() {
        return Mth.clamp(option(CAPACITY, Integer.class, 1024), 1, MAX_CAPACITY);
    }

    public VFXSpace space() {
        return VFXSpace.of(option(SPACE, String.class, ""));
    }

    @Override
    public List<String> optionChoices(String optionId) {
        return SPACE.equals(optionId) ? VFXSpace.IDS : List.of();
    }
}
