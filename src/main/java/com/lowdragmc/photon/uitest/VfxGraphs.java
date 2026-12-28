package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.BlockNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.InheritBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;

/** One particle system being put together in code, with the four contexts nearly every one has. */
final class VfxGraphs {
    final VFXGraph graph;
    final ContextNodeModel spawn;
    final ContextNodeModel initialize;
    final ContextNodeModel update;
    final ContextNodeModel output;
    private ContextNodeModel lastUpdate;

    VfxGraphs(VFXGraph graph) {
        this(graph, QuadOutputContext.class);
    }

    VfxGraphs(VFXGraph graph, Class<? extends OutputContext> outputType) {
        this.graph = graph;
        spawn = graph.addContext(SpawnContext.class, 0, -400);
        initialize = graph.addContext(InitializeContext.class, 0, -200);
        update = graph.addContext(UpdateContext.class, 0, 0);
        output = graph.addContext(outputType, 0, 200);
        lastUpdate = update;
        graph.flow(spawn, initialize);
        graph.flow(initialize, update);
        graph.flow(update, output);
    }

    VfxGraphs capacity(int capacity) {
        VFXGraph.setOption(initialize, InitializeContext.CAPACITY, capacity);
        return this;
    }

    VfxGraphs space(String space) {
        VFXGraph.setOption(initialize, InitializeContext.SPACE, space);
        return this;
    }

    VfxGraphs rate(float perSecond) {
        VFXGraph.setInput(graph.addBlock(spawn, SpawnRateBlock.class), "rate", perSecond);
        return this;
    }

    VfxGraphs burst(float count) {
        VFXGraph.setInput(graph.addBlock(spawn, SpawnBurstBlock.class), "count", count);
        return this;
    }

    /** A block that overwrites its attribute with one value at birth. */
    VfxGraphs start(Class<? extends SetAttributeBlock> block, Object value) {
        VFXGraph.setInput(graph.addBlock(initialize, block), "value", value);
        return this;
    }

    VfxGraphs startBetween(Class<? extends SetAttributeBlock> block, Object a, Object b) {
        var model = graph.addBlock(initialize, block);
        VFXGraph.setOption(model, SetAttributeBlock.RANDOM, SetAttributeBlock.PER_COMPONENT);
        VFXGraph.setInput(model, "a", a);
        VFXGraph.setInput(model, "b", b);
        return this;
    }

    /** Another round over the particles, between what there is so far and the output. */
    ContextNodeModel stage(int iterations) {
        var stage = graph.addContext(SimulationStageContext.class, 0, 100);
        VFXGraph.setOption(stage, SimulationStageContext.ITERATIONS, iterations);
        graph.flow(lastUpdate, stage);
        lastUpdate = stage;
        return stage;
    }

    /** Has this system's particles set off births in {@code other}; the block, to say when and how many. */
    NodeModel trigger(String when, VfxGraphs other) {
        var block = each(TriggerBlock.class);
        VFXGraph.setOption(block, TriggerBlock.WHEN, when);
        graph.connect(block, TriggerBlock.EVENT, other.initialize, VFXContext.FLOW_IN);
        return block;
    }

    /** Every step, what the node gives into the attribute. */
    void store(NodeModel from, String port, String attribute) {
        var block = each(SetAttributeBlock.Any.class);
        VFXGraph.setOption(block, AttributeOption.ATTRIBUTE, attribute);
        graph.connect(from, port, block, "value");
    }

    VfxGraphs inherit(String attribute) {
        VFXGraph.setOption(graph.addBlock(initialize, InheritBlock.class), AttributeOption.ATTRIBUTE, attribute);
        return this;
    }

    NodeModel each(Class<? extends BlockNode> block) {
        return graph.addBlock(update, block);
    }
}
