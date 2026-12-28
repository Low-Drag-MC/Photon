package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.ShaderGraphModelBase;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.graph.CustomGraphModelImpl;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.photon.client.shadergraph.PhotonShaderFunctionGraph;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;

/** The graph model: value wires convert as in a shader graph, flow wires only join contexts that follow each other. */
public class VFXGraphModel extends ShaderGraphModelBase {
    public VFXGraphModel(Graph graph) {
        super(graph);
    }

    @Override
    public boolean canAssignTo(PortModel destination, PortModel source) {
        boolean flow = destination.getDataTypeHandle().equals(TypeHandles.EXECUTION_FLOW);
        if (flow != source.getDataTypeHandle().equals(TypeHandles.EXECUTION_FLOW)) return false;
        if (!flow) return super.canAssignTo(destination, source);
        var target = VFXContext.of(destination.getNodeModel());
        return target != null && target.acceptsFlow(source);
    }

    @Override
    public CustomGraphModelImpl createLocalSubgraphInstance() {
        return createLocalSubgraphInstance(PhotonShaderFunctionGraph.class);
    }
}
