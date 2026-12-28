package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.gui.SourceValueConfigurators;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import java.util.List;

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
    /** The material and the other render settings, an {@link OutputLook}. */
    public static final String LOOK = "look";

    public static final String LIGHT_FULL = "Full Bright";
    /** The light where the effect object is. */
    public static final String LIGHT_OBJECT = "Object";
    /** Each particle's {@code light} attribute. */
    public static final String LIGHT_PARTICLE = "Particle";
    /** The light where each particle is. */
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
        context.addOption(NAME, TypeHandles.STRING).withDefaultValue("").build();
        choices.add(context, LIGHTING, LIGHTS);
        context.addOption(LOOK, VFXTypes.LOOK).withDefaultValue(OutputLook.defaultValue()).showInInspectorOnly()
                .withConfigurable((value, type) -> SourceValueConfigurators.look(value, shape())).build();
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        nameAndLight(context);
        choices.add(context, SORT, SORTS);
        context.addOption(CULL, TypeHandles.BOOL).withDefaultValue(false).build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        flowIn(context);
    }

    /** What becomes of a particle. */
    public abstract CompiledVFX.Shape shape();

    public final OutputLook look() {
        return option(LOOK, OutputLook.class, OutputLook.defaultValue());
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

    @Override
    public List<String> optionChoices(String optionId) {
        return LIGHTING.equals(optionId) ? LIGHTS : SORT.equals(optionId) ? SORTS : List.of();
    }

    /** What the user calls it, empty when they did not name it. */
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
}
