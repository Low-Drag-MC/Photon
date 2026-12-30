package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.ShaderFunctionGraph;
import com.lowdragmc.kilagraph.rendertype.ShaderFunctionGraphModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.Node;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.graph.CustomGraphModelImpl;
import java.util.List;

/**
 * What {@link VFXGraph}s use in several places: its input variables are given, its output variables come back. The nodes
 * in it see the particle it is worked out for, as if they were where it is used.
 */
public class VFXFunctionGraph extends Graph {
    @Override
    protected CustomGraphModelImpl createGraphModel() {
        return new ShaderFunctionGraphModel(this) {
            @Override
            public CustomGraphModelImpl createLocalSubgraphInstance() {
                return createLocalSubgraphInstance(VFXFunctionGraph.class);
            }
        };
    }

    @Override
    public List<Class<? extends Node>> getSupportNodes() {
        return VFXGraph.operators();
    }

    @Override
    public List<TypeHandle> getSupportTypes() {
        return VFXTypes.ALL;
    }

    @Override
    public List<TypeHandle> getVariableSupportTypes() {
        return VFXTypes.VARIABLES;
    }

    @Override
    public List<TypeHandle> getLibrarySupportTypes() {
        return RenderTypeGraphTypes.CONSTANT_SUPPORT_TYPES;
    }

    @Override
    public boolean acceptsSubgraphGraph(Graph other) {
        return isFunction(other);
    }

    /** Whether a VFX graph can use {@code graph} as one: shader functions are, too. */
    static boolean isFunction(Graph graph) {
        return graph instanceof VFXFunctionGraph || graph instanceof ShaderFunctionGraph;
    }
}
