package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.inherit.EmitterLink;
import net.minecraft.util.Mth;

@NodeAttribute(name = "vfx_initialize", group = "vfx_context", graphTypes = VFXGraph.class, priority = 90)
public class InitializeContext extends VFXContext {
    /** What other systems of the graph call this one; see {@code OtherParticleNode}. */
    public static final String NAME = "name";
    public static final String CAPACITY = "capacity";
    public static final String SPACE = "space";
    /** The emitter of the library this one follows, see {@code Inheritance}. */
    public static final String PARENT = "parent";
    /** What the 65535 work groups of one dispatch reach, rounded. */
    public static final int MAX_CAPACITY = 4_000_000;

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(NAME, TypeHandles.STRING).withDefaultValue("").build();
        context.addOption(CAPACITY, TypeHandles.INT).withDefaultValue(1024).build();
        choices.add(context, SPACE, VFXSpace.IDS, VFXSpace::label);
        context.addOption(PARENT, VFXTypes.LINK).withDefaultValue(EmitterLink.NONE).withoutConfigurator().build();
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

    public EmitterLink link() {
        return option(PARENT, EmitterLink.class, EmitterLink.NONE);
    }

    public int capacity() {
        return Mth.clamp(option(CAPACITY, Integer.class, 1024), 1, MAX_CAPACITY);
    }

    public VFXSpace space() {
        return VFXSpace.of(option(SPACE, String.class, ""));
    }
}
