package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.List;

/**
 * Bands facing the camera, each through all particles with the same {@code stripIndex}: trails, when a trigger leaves
 * particles behind that inherit it from the one they follow, and ropes or beams, when the particles are laid out.
 */
@NodeAttribute(name = "vfx_output_ribbon", group = "vfx_context", graphTypes = VFXGraph.class, priority = 68)
public class RibbonOutputContext extends OutputContext {
    /** What decides which particle comes next. */
    public static final String CONNECT = "connect";
    public static final String BY_BIRTH = "In Birth Order";
    /** Their {@code stripPosition}. */
    public static final String BY_POSITION = "By Strip Position";
    private static final List<String> CONNECTS = List.of(BY_BIRTH, BY_POSITION);

    /** The texture coordinate along it. */
    public static final String TEXTURE = "texture";
    public static final String STRETCH = "Stretch";
    public static final String PER_SEGMENT = "Per Segment";
    public static final String OVER_LIFE = "Over Life";
    /** Their {@code stripCoordinate}. */
    public static final String BY_COORDINATE = "By Strip Coordinate";
    private static final List<String> TEXTURES = List.of(STRETCH, PER_SEGMENT, OVER_LIFE, BY_COORDINATE);

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        nameAndLight(context);
        choices.add(context, CONNECT, CONNECTS);
        choices.add(context, TEXTURE, TEXTURES);
    }

    @Override
    public List<String> optionChoices(String optionId) {
        return CONNECT.equals(optionId) ? CONNECTS : TEXTURE.equals(optionId) ? TEXTURES : super.optionChoices(optionId);
    }

    public String connect() {
        return option(CONNECT, String.class, BY_BIRTH);
    }

    public String texture() {
        return option(TEXTURE, String.class, STRETCH);
    }

    @Override
    public String sort() {
        return SORT_OFF;
    }

    @Override
    public boolean culls() {
        return false;
    }

    @Override
    public CompiledVFX.Shape shape() {
        return CompiledVFX.Shape.RIBBON;
    }
}
