package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.port.PortConnectorUI;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ICustomNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope.Firing;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Has a particle set something off: births in another system, or in its own, and events for code. Whoever is born of
 * it can read the particle's attributes as its source.
 */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_trigger", group = "vfx_block/vfx_event", graphTypes = VFXGraph.class, priority = 10)
public class TriggerBlock extends VFXBlock {
    /** The output its events leave through. */
    public static final String EVENT = "event";
    public static final String WHEN = "when";
    public static final String DEATH = "On Death";
    public static final String BIRTH = "On Birth";
    public static final String COLLISION = "On Collision";
    public static final String OVER_TIME = "Over Time";
    public static final String OVER_DISTANCE = "Over Distance";
    public static final String ALWAYS = "Every Step";
    private static final List<String> WHENS = List.of(DEATH, BIRTH, COLLISION, OVER_TIME, OVER_DISTANCE, ALWAYS);

    public static boolean is(@Nullable Object model) {
        return model instanceof ICustomNodeModel custom && custom.getNode() instanceof TriggerBlock;
    }

    public static boolean isActive(@Nullable Object model) {
        return is(model) && model instanceof NodeModel node && node.getState() != ModelState.DISABLED;
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, WHEN, WHENS);
    }

    private String when() {
        return option(WHEN, String.class, DEATH);
    }

    @Override
    public boolean isLast() {
        return when().equals(DEATH);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (when().equals(OVER_TIME) || when().equals(OVER_DISTANCE)) {
            number(context, "rate", 10f);
        } else {
            context.addInputPort("count", TypeHandles.INT).withDefaultValue(1);
        }
        context.addInputPort("condition", TypeHandles.BOOL).withDefaultValue(true);
        context.addOutputPort(EVENT, TypeHandles.EXECUTION_FLOW).withConnectorUI(PortConnectorUI.FLOW).build();
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var condition = ctx.input("condition");
        switch (when()) {
            case OVER_TIME -> vfx.fire(Firing.ALONG_TIME, when(condition + "", ctx.input("rate") + ""));
            case OVER_DISTANCE -> vfx.fire(Firing.ALONG_PATH, when(condition + "", ctx.input("rate") + ""));
            case BIRTH -> vfx.fire(Firing.NOW, when(vfx.isNewborn() + " && " + condition, count(ctx)));
            case COLLISION -> vfx.fire(Firing.NOW, when(vfx.read(VFXAttributes.COLLIDED) + " && " + condition, count(ctx)));
            case ALWAYS -> vfx.fire(Firing.NOW, when(condition + "", count(ctx)));
            default -> vfx.fire(Firing.AT_DEATH, when(condition + "", count(ctx)));
        }
    }

    private static String count(ShaderCompileContext ctx) {
        return "float(" + ctx.input("count") + ")";
    }

    private static String when(String condition, String amount) {
        return "(" + condition + " ? " + amount + " : 0.0)";
    }
}
