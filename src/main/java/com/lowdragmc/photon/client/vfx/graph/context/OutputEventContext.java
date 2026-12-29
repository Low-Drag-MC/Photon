package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.Reactions;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.gui.SourceValueConfigurators;
import net.minecraft.util.Mth;

/** Has the effect do something wherever a Trigger fires, and tells listeners in code, a few frames later: sounds, a shaking camera, damage. */
@NodeAttribute(name = "vfx_output_event", group = "vfx_context", graphTypes = VFXGraph.class, priority = 60)
public class OutputEventContext extends VFXContext {
    public static final String NAME = "name";
    /** The most it passes on between two frames. */
    public static final String CAPACITY = "capacity";
    /** {@link Reactions}: what the effect does by itself. */
    public static final String REACTIONS = "reactions";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(NAME, TypeHandles.STRING).withDefaultValue("OnOutput").build();
        context.addOption(CAPACITY, TypeHandles.INT).withDefaultValue(64).build();
        context.addOption(REACTIONS, VFXTypes.REACTIONS).withDefaultValue(Reactions.NONE).showInInspectorOnly()
                .withConfigurable((value, type) -> SourceValueConfigurators.reactions(value)).build();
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

    public Reactions reactions() {
        return option(REACTIONS, Reactions.class, Reactions.NONE);
    }

    public int capacity() {
        return Mth.clamp(option(CAPACITY, Integer.class, 64), 1, 4096);
    }
}
