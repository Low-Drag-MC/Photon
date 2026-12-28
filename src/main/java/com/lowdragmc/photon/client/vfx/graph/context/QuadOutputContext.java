package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

/** A quad per particle, facing the camera unless something in the system orients it. */
@NodeAttribute(name = "vfx_output_quad", group = "vfx_context", graphTypes = VFXGraph.class, priority = 70)
public class QuadOutputContext extends OutputContext {
    /** The sprite sheet {@code texIndex} counts through. */
    public static final String COLUMNS = "columns";
    public static final String ROWS = "rows";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        super.onDefineOptions(context);
        context.addOption(COLUMNS, TypeHandles.INT).withDefaultValue(1).build();
        context.addOption(ROWS, TypeHandles.INT).withDefaultValue(1).build();
    }

    public int columns() {
        return Math.max(1, option(COLUMNS, Integer.class, 1));
    }

    public int rows() {
        return Math.max(1, option(ROWS, Integer.class, 1));
    }

    @Override
    public CompiledVFX.Shape shape() {
        return CompiledVFX.Shape.QUAD;
    }
}
