package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.gui.SourceValueConfigurators;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Turns living particles into something to draw, once per frame and view. Its blocks change what is drawn, never the
 * simulation. The material and the rest of the render state are its {@link #LOOK}; an object playing the graph can
 * have settings of its own instead.
 */
public abstract class OutputContext extends VFXContext {
    public static final String NAME = "name";
    public static final String LIGHTING = "lighting";
    public static final String SORT = "sort";
    public static final String CULL = "cull";
    /** Whether they are in the shadow map of a shader pack. */
    public static final String SHADOW = "castsShadow";
    /** Particles are drawn from here on, in blocks from the camera. */
    public static final String NEAREST = "minDistance";
    /** Up to here; 0 for however far. */
    public static final String FARTHEST = "maxDistance";
    /** By what share of the distance particles differ in where they start and stop being drawn, for them to change over one by one. */
    public static final String SPREAD = "distanceSpread";
    /** An {@link OutputLook}. */
    public static final String LOOK = "look";

    public static final String LIGHT_FULL = "Full Bright";
    public static final String LIGHT_OBJECT = "Object";
    public static final String LIGHT_PARTICLE = "Particle";
    public static final String LIGHT_WORLD = "World";
    private static final List<String> LIGHTS = List.of(LIGHT_FULL, LIGHT_OBJECT, LIGHT_WORLD, LIGHT_PARTICLE);

    /** Far to near when the material blends in a way that depends on the order. */
    public static final String SORT_AUTO = "Auto";
    public static final String SORT_OFF = "Off";
    public static final String SORT_FAR_FIRST = "Far First";
    public static final String SORT_NEAR_FIRST = "Near First";
    public static final String SORT_OLD_FIRST = "Old First";
    public static final String SORT_YOUNG_FIRST = "Young First";
    private static final List<String> SORTS =
            List.of(SORT_AUTO, SORT_OFF, SORT_FAR_FIRST, SORT_NEAR_FIRST, SORT_OLD_FIRST, SORT_YOUNG_FIRST);

    protected final void nameAndLight(IOptionDefinitionContext context) {
        nameAndLight(context, LIGHTS);
    }

    protected final void nameAndLight(IOptionDefinitionContext context, List<String> lights) {
        context.addOption(NAME, TypeHandles.STRING).withDefaultValue("").build();
        choices.add(context, LIGHTING, lights);
        context.addOption(LOOK, VFXTypes.LOOK).withDefaultValue(OutputLook.defaultValue()).showInInspectorOnly()
                .withConfigurable((value, type) -> SourceValueConfigurators.look(value, shape(), isGivenMesh())).build();
    }

    protected final void shadowOption(IOptionDefinitionContext context) {
        context.addOption(SHADOW, TypeHandles.BOOL).withDefaultValue(false).build();
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        nameAndLight(context);
        choices.add(context, SORT, SORTS);
        context.addOption(CULL, TypeHandles.BOOL).withDefaultValue(false).build();
        context.addOption(NEAREST, TypeHandles.FLOAT).withDefaultValue(0f).build();
        context.addOption(FARTHEST, TypeHandles.FLOAT).withDefaultValue(0f).build();
        context.addOption(SPREAD, TypeHandles.FLOAT).withDefaultValue(0f).build();
        shadowOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        flowIn(context);
    }

    public abstract CompiledVFX.Shape shape();

    /** Whether an input says what it draws, not its look. */
    protected boolean isGivenMesh() {
        return false;
    }

    /** The look of one that somebody adds by hand, for it to show something sensible right away. */
    protected OutputLook firstLook() {
        return OutputLook.defaultValue();
    }

    /** Whether somebody chose how it looks. */
    public final boolean hasOwnLook() {
        return !look().equals(OutputLook.defaultValue()) && !look().equals(firstLook());
    }

    /** Gives {@code context} what it begins with when it is added by hand. */
    public static void dress(ContextNodeModel context) {
        if (!(of(context) instanceof OutputContext output)) return;
        var first = output.firstLook();
        if (first.equals(OutputLook.defaultValue())) return;
        VFXGraph.setOption(context, LOOK, first);
        if (output.shape() != CompiledVFX.Shape.RIBBON) VFXGraph.setOption(context, LIGHTING, LIGHT_WORLD);
    }

    public final OutputLook look() {
        return option(LOOK, OutputLook.class, OutputLook.defaultValue());
    }

    /** Whether its particles fill the space around them with smoke. */
    public boolean fills() {
        return false;
    }

    /** What this kind of output works out for each particle after its blocks ran, for its part of the kernel. */
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
    }

    @Override
    public VFXStage stage() {
        return VFXStage.OUTPUT;
    }

    @Override
    public boolean acceptsFlow(PortModel source) {
        return comesFrom(source, InitializeContext.class) || comesFrom(source, UpdateContext.class);
    }

    /** Empty when the user did not name it. */
    public String name() {
        return option(NAME, String.class, "").strip();
    }

    public String sort() {
        return option(SORT, String.class, SORT_AUTO);
    }

    public String lighting() {
        return option(LIGHTING, String.class, LIGHT_FULL);
    }

    public boolean culls() {
        return option(CULL, Boolean.class, false);
    }

    public boolean castsShadow() {
        return option(SHADOW, Boolean.class, false);
    }

    /** {@link #SPREAD}, from 0 to 1. */
    public float spread() {
        return Math.clamp(option(SPREAD, Float.class, 0f), 0, 1);
    }

    /** Null for however near or far. */
    @Nullable
    public CompiledVFX.Range range() {
        float nearest = Math.max(option(NEAREST, Float.class, 0f), 0);
        float farthest = option(FARTHEST, Float.class, 0f);
        return nearest <= 0 && farthest <= 0 ? null : new CompiledVFX.Range(nearest, farthest > 0 ? farthest : CompiledVFX.Range.ENDLESS);
    }
}
