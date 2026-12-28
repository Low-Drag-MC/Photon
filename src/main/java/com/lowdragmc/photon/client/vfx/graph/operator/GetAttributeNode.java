package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import java.util.List;

/** What the particle has for an attribute right where the value is used: blocks further up have changed it already. */
@NodeAttribute(name = "vfx_get_attribute", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 10)
public class GetAttributeNode extends VFXOperator {
    public static final String VALUE = "value";
    public static final String FROM = "from";
    public static final String PARTICLE = "This Particle";
    /** Whose trigger, or which event, caused the birth. */
    public static final String SOURCE = "Source";

    private VFXAttribute attribute() {
        return AttributeOption.of(getNodeModel());
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        AttributeOption.define(context);
        choice(context, FROM, List.of(PARTICLE, SOURCE));
        if (attribute().meaning() != Meaning.PLAIN) spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addOutputPort(VALUE, AttributeOption.portType(attribute().type()));
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var value = SOURCE.equals(option(FROM, String.class, PARTICLE)) ? vfx.readSource(attribute()) : vfx.read(attribute());
        ctx.output(VALUE, vfx.fromSimulation(value, attribute().meaning(), space(SPACE)));
    }
}
