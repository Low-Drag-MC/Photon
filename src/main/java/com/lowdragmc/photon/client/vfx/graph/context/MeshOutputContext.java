package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

/** A copy of a mesh per particle. Which mesh is part of its look, like the material. */
@NodeAttribute(name = "vfx_output_mesh", group = "vfx_context", graphTypes = VFXGraph.class, priority = 69)
public class MeshOutputContext extends OutputContext {
    @Override
    public CompiledVFX.Shape shape() {
        return CompiledVFX.Shape.MESH;
    }
}
