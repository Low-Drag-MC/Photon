package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

/** Particles are born whenever code sends the effect an event of this name; what it sent along is their source. */
@NodeAttribute(name = "vfx_event", group = "vfx_context", graphTypes = VFXGraph.class, priority = 98)
public class EventContext extends VFXContext {
    public static final String NAME = "name";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(NAME, TypeHandles.STRING).withDefaultValue("OnEvent").build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        flowOut(context);
    }

    @Override
    public VFXStage stage() {
        return VFXStage.SPAWN;
    }

    @Override
    public boolean acceptsFlow(PortModel source) {
        return false;
    }

    public String name() {
        return option(NAME, String.class, "").strip();
    }
}
