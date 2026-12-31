package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.render.OutputLook;

/** Joins the cells of a grid one cell thick to a sheet: wherever its blocks move them to, and with their colors in between. */
@NodeAttribute(name = "vfx_output_surface", group = "vfx_context", graphTypes = VFXGraph.class, priority = 67)
public class SurfaceOutputContext extends OutputContext {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        nameAndLight(context);
        shadowOption(context);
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
    protected OutputLook firstLook() {
        return OutputLook.defaultValue().with(MaterialLibrary.plain(0.35f, 0.3f), BlendMode.Preset.OPAQUE);
    }

    @Override
    public CompiledVFX.Shape shape() {
        return CompiledVFX.Shape.SURFACE;
    }
}
