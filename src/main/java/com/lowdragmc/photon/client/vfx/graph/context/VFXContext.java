package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.kilagraph.graph.util.NodeDescriptions;
import com.lowdragmc.kilagraph.graph.util.NodeTooltipHelper;
import com.lowdragmc.kilagraph.rendertype.compiler.IShaderNodeDescription;
import com.lowdragmc.kilagraph.rendertype.compiler.NodeDisplayNames;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.ContextNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.port.PortConnectorUI;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.port.PortOrientation;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ICustomNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.Choices;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** A stage of a particle system. Its blocks run top to bottom, and it runs before the contexts below it. */
public abstract class VFXContext extends ContextNode implements IShaderNodeDescription {
    public static final String FLOW_IN = "flowIn";
    public static final String FLOW_OUT = "flowOut";

    protected final Choices choices = new Choices();

    public abstract VFXStage stage();

    /** Whether the wire coming from {@code source}, a flow output, may end in this context. */
    public abstract boolean acceptsFlow(PortModel source);

    @Nullable
    public static VFXContext of(@Nullable Object model) {
        return model instanceof ICustomNodeModel custom && custom.getNode() instanceof VFXContext context ? context : null;
    }

    protected static boolean comesFrom(PortModel source, Class<? extends VFXContext> type) {
        return type.isInstance(of(source.getNodeModel()));
    }

    protected static void flowIn(IPortDefinitionContext context) {
        context.addInputPort(FLOW_IN, TypeHandles.EXECUTION_FLOW).withDisplayName(Component.empty())
                .withOrientation(PortOrientation.Vertical).withConnectorUI(PortConnectorUI.FLOW).build();
    }

    protected static void flowOut(IPortDefinitionContext context) {
        context.addOutputPort(FLOW_OUT, TypeHandles.EXECUTION_FLOW).withDisplayName(Component.empty())
                .withOrientation(PortOrientation.Vertical).withConnectorUI(PortConnectorUI.FLOW).build();
    }

    /** All there are of {@link #section}, in the order they are shown in. */
    public List<String> sections() {
        return List.of();
    }

    /** What an option or an input is shown under with others like it, where there are many of them; null for by itself. */
    @Nullable
    public String section(String setting) {
        return null;
    }

    /** Inputs with one value for all particles: a constant or a variable. Nothing is computed for them. */
    public List<String> shared() {
        return List.of();
    }

    public <T> T option(String id, Class<T> type, T fallback) {
        return optionOf(this.getNodeModel(), id, type, fallback);
    }

    public static <T> T optionOf(@Nullable AbstractNodeModel model, String id, Class<T> type, T fallback) {
        var option = model instanceof NodeModel node ? node.getNodeOptionById(id) : null;
        var value = option == null ? null : option.tryGetValue(Object.class).result().orElse(null);
        if (type.isInstance(value)) return type.cast(value);
        if (value instanceof Number number && type == Integer.class) return type.cast(number.intValue());
        if (value instanceof Number number && type == Float.class) return type.cast(number.floatValue());
        return fallback;
    }

    @Override
    public Component getFieldDisplayName(String id) {
        return Choices.field(this, id);
    }

    @Override
    public List<String> optionChoices(String optionId) {
        return choices.of(optionId);
    }

    @Override
    public Component optionChoiceLabel(String optionId, String choice) {
        return choices.shown(optionId, choice);
    }

    @Override
    public void setImplementation(NodeModel nodeModel) {
        super.setImplementation(nodeModel);
        NodeTooltipHelper.apply(nodeModel, NodeTooltipHelper.defaultTooltip(this));
    }

    @Override
    @Nullable
    public UIElement createDescriptionUI() {
        return NodeDescriptions.build(this);
    }

    @Override
    public Component getDisplayName() {
        return NodeDisplayNames.fromAttribute(this);
    }
}
