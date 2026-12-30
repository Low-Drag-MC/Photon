package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderBlockNode;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.Choices;
import com.lowdragmc.photon.client.vfx.graph.Per;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * One thing done to a particle, or by a spawner. {@code @UseWithContext} says where it can go: one of the contexts, or
 * a base like {@link OutputContext}.
 */
public abstract class VFXBlock extends ShaderBlockNode {
    public static final String SPACE = "space";
    /** What decides whether it does anything, for each particle and each step; nothing to be told unless someone uses it. */
    public static final String ONLY_WHEN = "only_when";

    private final Choices choices = new Choices();

    /** Emits the statements. Inputs are read with {@code ctx.input}, the particle and the system through {@code vfx}. */
    public abstract void emit(ShaderCompileContext ctx, VFXScope vfx);

    /**
     * Whether it is about how a particle ends. It then comes after everything else in the step, wherever it stands:
     * what comes later could still kill the particle.
     */
    public boolean isLast() {
        return false;
    }

    /** See {@link VFXContext#shared}. */
    public List<String> shared() {
        return List.of();
    }

    /** Whether it can be made to depend on something. */
    protected boolean canDepend() {
        return true;
    }

    @Override
    public final void onDefineCommonPorts(IPortDefinitionContext context) {
        if (canDepend() && !carries()) context.addInputPort(ONLY_WHEN, TypeHandles.BOOL).withDefaultValue(true);
    }

    /** What the block of {@code node} depends on; null for one that is never asked. */
    @Nullable
    public static PortModel dependsOn(NodeModel node) {
        return VFXGraph.nodeOf(node) instanceof VFXBlock ? node.getInputsById().get(ONLY_WHEN) : null;
    }

    /** Whether {@code port} is a condition that nobody set. */
    public static boolean isUnset(PortModel port) {
        return port.getUniqueName().equals(ONLY_WHEN) && VFXOutline.sourceOf(port) == null
                && !(port.getEmbeddedValue() != null && Boolean.FALSE.equals(port.getEmbeddedValue().getValue()));
    }

    /** Whether particles may end by it before their time, so that nobody can tell how many there will be. */
    public boolean mayEnd() {
        return option("kill", Boolean.class, false);
    }

    /** Someone put it into {@code context}, which may need something for it to show. */
    public void added(ContextNodeModel context) {
    }

    /**
     * Emits statements that are to run once a step for a living particle, for a block that {@link #isLast}: its stage may
     * have several iterations, and what is dead stays in the list until the end of the step.
     */
    protected static void onceForLiving(ShaderCompileContext ctx, VFXScope vfx, Runnable statements) {
        ctx.line("if (p_alive" + (vfx.iterations() > 1 ? " && " + vfx.iteration() + " == " + (vfx.iterations() - 1) : "") + ") {");
        statements.run();
        ctx.line("}");
    }

    /**
     * Whether it sees to where the particles go itself. They have already been moved when the stage begins, which only
     * moves on those just born. What it does to the velocities of the others is for the next time, in
     * {@link VFXAttributes#PUSH}.
     */
    public boolean carries() {
        return false;
    }

    /** How much more room its editors take than a row per option and port, for {@link VFXGraph#arrange}. */
    public float extraHeight() {
        return 0;
    }

    /** Works while ports are defined, too. */
    protected final <T> T option(String id, Class<T> type, T fallback) {
        return VFXContext.optionOf(getNodeModel(), id, type, fallback);
    }

    protected final void choice(IOptionDefinitionContext context, String id, List<String> values) {
        choices.add(context, id, values);
    }

    /** For who draws random numbers or counts: whether each particle gets a value, or each strip. */
    protected final void perOption(IOptionDefinitionContext context) {
        choices.add(context, Per.OPTION, List.of(Per.PARTICLE, Per.STRIP));
    }

    protected final void flag(IOptionDefinitionContext context, String id, boolean value) {
        context.addOption(id, TypeHandles.BOOL).withDefaultValue(value).build();
    }

    protected final void spaceOption(IOptionDefinitionContext context) {
        choices.add(context, SPACE, VFXSpace.IDS, VFXSpace::label);
    }

    protected final VFXSpace space() {
        return VFXSpace.of(option(SPACE, String.class, VFXSpace.LOCAL.id()));
    }

    /** What takes a length in the {@link #space()} of the block to one in the simulation's; empty when they are the same. */
    protected final String scale(VFXScope vfx) {
        return space() == vfx.space() ? "" : " * length(" + vfx.toSimulation(
                new ShaderExpr("vec3(0.0, 1.0, 0.0)", GlslType.VEC3), VFXAttribute.Meaning.DIRECTION, space()) + ")";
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

    protected static void number(IPortDefinitionContext context, String port, float value) {
        context.addInputPort(port, TypeHandles.FLOAT).withDefaultValue(value);
    }

    protected static void vector(IPortDefinitionContext context, String port, float x, float y, float z) {
        context.addInputPort(port, RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f(x, y, z));
    }

    protected static TypeHandle portType(VFXAttribute attribute) {
        if (attribute == VFXAttributes.COLOR) return TypeHandles.HDR_COLOR;
        return portType(attribute.type());
    }

    protected static TypeHandle portType(GlslType type) {
        return AttributeOption.portType(type);
    }
}
