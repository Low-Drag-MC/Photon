package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.Node;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.variable.VariableKind;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.GraphNodeCreationData;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.SpawnFlags;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.graph.CustomGraphModelImpl;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.variable.VariableDeclarationModelBase;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

/** Puts a {@link VFXFunctionGraph} together in code. */
public final class VFXFunctionBuilder {
    private static final int COLUMN = 220, ROW = 90;

    private final VFXFunctionGraph graph = new VFXFunctionGraph();
    private int inputs, outputs;

    public VFXFunctionGraph graph() {
        return graph;
    }

    public NodeModel node(Class<? extends Node> type, float column, float row) {
        return (NodeModel) CustomGraphModelImpl.createNodeFromData(new GraphNodeCreationData(graph.graphModel, new Vector2f(column * COLUMN, row * ROW), SpawnFlags.DEFAULT, null), type);
    }

    /** Code, with its inputs and outputs as in {@link VFXSystemBuilder#spec}. */
    public NodeModel code(float column, float row, String inputs, String outputs, String body) {
        var node = node(ExpressionNode.class, column, row);
        VFXGraph.setOption(node, ExpressionNode.OPTION, VFXSystemBuilder.spec(inputs, outputs, body));
        return node;
    }

    /** @return the port that calls have for it */
    public String input(String name, TypeHandle type, @Nullable Object value, NodeModel to, String port) {
        var variable = (VariableDeclarationModelBase) graph.graphModel.createVariable(name, type, value, VariableKind.INPUT);
        wire(graph.graphModel.createVariableNode(variable, new Vector2f(0, inputs++ * ROW), null, null).getOutputPort(), to.getInputsById().get(port));
        return variable.getUid().toString();
    }

    /** @return the port that calls have for it */
    public String output(String name, TypeHandle type, NodeModel from, String port) {
        var variable = (VariableDeclarationModelBase) graph.graphModel.createVariable(name, type, null, VariableKind.OUTPUT);
        var at = new Vector2f(from.getPosition().x + 1.4f * COLUMN, outputs++ * ROW);
        wire(from.getOutputsById().get(port), graph.graphModel.createVariableNode(variable, at, null, null).getInputPort());
        return variable.getUid().toString();
    }

    /** @return the ports that calls have for what goes in and comes out as it is */
    public List<String> through(String name, TypeHandle type, @Nullable Object value) {
        var ports = new ArrayList<String>();
        PortModel given = null;
        for (var kind : List.of(VariableKind.INPUT, VariableKind.OUTPUT)) {
            var variable = (VariableDeclarationModelBase) graph.graphModel.createVariable(name, type, value, kind);
            var node = graph.graphModel.createVariableNode(variable, new Vector2f(given == null ? 0 : COLUMN, inputs * ROW), null, null);
            if (given == null) given = node.getOutputPort();
            else wire(given, node.getInputPort());
            ports.add(variable.getUid().toString());
        }
        inputs++;
        return ports;
    }

    public void wire(NodeModel from, String output, NodeModel to, String input) {
        wire(from.getOutputsById().get(output), to.getInputsById().get(input));
    }

    private void wire(PortModel output, PortModel input) {
        graph.graphModel.createWire(input, output);
    }
}
