package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderNode;
import com.lowdragmc.kilagraph.rendertype.compiler.StageAffinity;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.Choices;
import com.lowdragmc.photon.client.vfx.graph.Per;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.joml.Vector3f;

/** Means nothing outside a VFX graph. */
public abstract class VFXOperator extends ShaderNode {
    public static final String SPACE = "space";
    /** Which seconds are counted. */
    public static final String TIME = "time";
    public static final String EFFECT_TIME = "Effect Time";
    public static final String AGE = "Age";
    public static final String CUSTOM = "Custom";
    protected static final List<String> SECONDS = List.of(EFFECT_TIME, AGE, CUSTOM);
    private static final String OWN_TIME = "seconds";
    private final Choices choices = new Choices();

    protected abstract void emit(ShaderCompileContext ctx, VFXScope vfx);

    @Override
    public final void compile(ShaderCompileContext ctx) {
        var vfx = ctx.host(VFXScope.class);
        if (vfx != null) {
            emit(ctx, vfx);
            return;
        }
        for (var port : ctx.node().getOutputsByDisplayOrder()) {
            var type = GlslType.of(port.getDataTypeHandle());
            if (type != null) ctx.output(port.getUniqueName(), ctx.unavailable(type));
        }
    }

    @Override
    public StageAffinity stageAffinity() {
        return StageAffinity.COMPUTE_ONLY;
    }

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

    protected final void spaceOption(IOptionDefinitionContext context, String id) {
        choices.add(context, id, VFXSpace.IDS, VFXSpace::label);
    }

    /** One that knows more than the spaces particles are in. */
    protected final void spaceOption(IOptionDefinitionContext context, String id, List<String> among) {
        choices.add(context, id, among, space -> VFXSpace.IDS.contains(space) ? VFXSpace.label(space) : Choices.label(space));
    }

    protected final VFXSpace space(String id) {
        return VFXSpace.of(option(id, String.class, VFXSpace.LOCAL.id()));
    }

    protected final void secondsPort(IPortDefinitionContext context) {
        if (option(TIME, String.class, EFFECT_TIME).equals(CUSTOM)) number(context, OWN_TIME, 0f);
    }

    protected final ShaderExpr seconds(ShaderCompileContext ctx, VFXScope vfx) {
        return switch (option(TIME, String.class, EFFECT_TIME)) {
            case AGE -> vfx.read(VFXAttributes.AGE);
            case CUSTOM -> ctx.input(OWN_TIME);
            default -> vfx.system(SystemValue.TIME);
        };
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

    /** An input for a place in the world, for {@link #world} to read. */
    protected static void place(IPortDefinitionContext context, String port) {
        context.addInputPort(port, RenderTypeGraphTypes.VEC3).withoutConfigurator();
    }

    /** That place in world axes from the effect's origin on: where the particle is when nothing is wired to the input. */
    protected static ShaderExpr world(ShaderCompileContext ctx, VFXScope vfx, String port, VFXSpace space) {
        var place = ctx.isConnected(port) ? vfx.toSimulation(ctx.input(port), VFXAttribute.Meaning.POSITION, space)
                : vfx.read(VFXAttributes.POSITION);
        return ctx.temp(GlslType.VEC3, vfx.simulationToWorld(place, VFXAttribute.Meaning.POSITION).code());
    }

    /** The place wired to an input, or where the particle is; as it is seen from the object, unless {@code space} says other. */
    protected static ShaderExpr own(ShaderCompileContext ctx, VFXScope vfx, String port, VFXSpace space) {
        if (ctx.isConnected(port)) return ctx.input(port);
        if (vfx.stage() == VFXStage.SPAWN) return new ShaderExpr("vec3(0.0)", GlslType.VEC3);
        return ctx.temp(GlslType.VEC3, vfx.fromSimulation(vfx.read(VFXAttributes.POSITION), VFXAttribute.Meaning.POSITION, space).code());
    }

    /** Whether something reads that output, for one that takes a while to find out. */
    protected static boolean isRead(ShaderCompileContext ctx, String output) {
        var port = ctx.node().getOutputsById().get(output);
        return port != null && port.isConnected();
    }

    protected static void vector(IPortDefinitionContext context, String port, float x, float y, float z) {
        context.addInputPort(port, RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f(x, y, z));
    }
}
