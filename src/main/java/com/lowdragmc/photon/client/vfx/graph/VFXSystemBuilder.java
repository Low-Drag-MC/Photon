package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.BlockNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.InheritBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import com.lowdragmc.photon.client.vfx.render.VFXOutputSetting;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/**
 * Puts one particle system of a graph together in code, for presets and for mods that make graphs of their own:
 * <pre>{@code
 * var sparks = graph.system().capacity(2000).world();
 * sparks.spawn(SpawnRateBlock.class).input("rate", 200f);
 * sparks.start(SetAttributeBlock.Lifetime.class).between(0.5f, 1f);
 * sparks.update(GravityBlock.class);
 * sparks.output(QuadOutputContext.class).block(StretchBlock.class).input("bySpeed", 0.2f);
 * graph.arrange();
 * }</pre>
 * Blocks run in the order they are added. Options and inputs go by the names the nodes give them; set the options of a
 * node first, they decide which inputs it has.
 */
public final class VFXSystemBuilder {
    private final VFXGraph graph;
    private final Context initialize;
    private Context last;
    @Nullable
    private Context spawner;
    @Nullable
    private Context updater;

    VFXSystemBuilder(VFXGraph graph) {
        this.graph = graph;
        initialize = context(InitializeContext.class);
        last = initialize;
    }

    /** A node being set up. */
    public static class Node {
        private final NodeModel model;

        private Node(NodeModel model) {
            this.model = model;
        }

        public final NodeModel model() {
            return model;
        }

        public Node option(String id, Object value) {
            VFXGraph.setOption(model, id, value);
            return this;
        }

        /** Labels it in the editor. */
        public Node called(String name) {
            model.setName(name);
            return this;
        }

        public Node input(String id, Object value) {
            VFXGraph.setInput(model, id, value);
            return this;
        }

        /** For the blocks that set an attribute: a random value between two, each component on its own. */
        public Node between(Object a, Object b) {
            return option(SetAttributeBlock.RANDOM, SetAttributeBlock.PER_COMPONENT).input("a", a).input("b", b);
        }

        /** The same with one random number for all of its components. */
        public Node onTheWay(Object a, Object b) {
            return option(SetAttributeBlock.RANDOM, SetAttributeBlock.UNIFORM).input("a", a).input("b", b);
        }
    }

    /** A context being set up. */
    public final class Context extends Node {
        private final ContextNodeModel context;

        private Context(ContextNodeModel context) {
            super(context);
            this.context = context;
        }

        public Node block(Class<? extends BlockNode> type) {
            return new Node(graph.addBlock(context, type));
        }

        @Override
        public Context option(String id, Object value) {
            super.option(id, value);
            return this;
        }

        @Override
        public Context input(String id, Object value) {
            super.input(id, value);
            return this;
        }

        /** For an output: how it is drawn. */
        public Context look(Consumer<VFXOutputSetting> settings) {
            var setting = ((OutputContext) VFXContext.of(context)).look().copy();
            settings.accept(setting);
            return option(OutputContext.LOOK, new OutputLook(setting));
        }

        /** For an output: the one material it is drawn with. */
        public Context material(IMaterial material, BlendMode.Preset blend) {
            return look(setting -> {
                var slot = new MaterialSetting(material);
                slot.setBlend(blend.create());
                setting.getMaterials().clear();
                setting.getMaterials().add(slot);
            });
        }
    }

    private Context context(Class<? extends VFXContext> type) {
        return new Context(graph.addContext(type, 0, 0));
    }

    private Context next(Class<? extends VFXContext> type) {
        var context = context(type);
        graph.flow(last.context, context.context);
        last = context;
        return context;
    }

    /** What the system is called, for others in the graph to find it by. */
    public VFXSystemBuilder named(String name) {
        initialize.option(InitializeContext.NAME, name);
        return this;
    }

    /** The most particles it can have at once. */
    public VFXSystemBuilder capacity(int particles) {
        initialize.option(InitializeContext.CAPACITY, particles);
        return this;
    }

    /** Leaves its particles behind when the object moves. */
    public VFXSystemBuilder world() {
        initialize.option(InitializeContext.SPACE, VFXSpace.WORLD.id());
        return this;
    }

    /** Where its particles come from; without a block here they only come from triggers and events. */
    public Context spawner() {
        if (spawner == null) {
            spawner = context(SpawnContext.class);
            graph.flow(spawner.context, initialize.context);
        }
        return spawner;
    }

    public Node spawn(Class<? extends BlockNode> block) {
        return spawner().block(block);
    }

    /** Appends a block that every particle runs once, when it is born. */
    public Node start(Class<? extends BlockNode> block) {
        return initialize.block(block);
    }

    /** Appends a block that every particle runs in each step, before any {@link #stage stages}. */
    public Node update(Class<? extends BlockNode> block) {
        if (updater == null) {
            if (last != initialize) throw new IllegalStateException("The update comes before stages and outputs");
            updater = next(UpdateContext.class);
        }
        return updater.block(block);
    }

    /** Another round over all particles in each step, after what there is so far. Add the outputs last. */
    public Context stage(int iterations) {
        return next(SimulationStageContext.class).option(SimulationStageContext.ITERATIONS, iterations);
    }

    public Context output(Class<? extends OutputContext> type) {
        if (updater == null && last == initialize) updater = next(UpdateContext.class);
        var output = context(type);
        graph.flow(last.context, output.context);
        return output;
    }

    /** Has its particles set off births in {@code other}; the block, to say how many. */
    public Node trigger(String when, VFXSystemBuilder other) {
        var block = update(TriggerBlock.class).option(TriggerBlock.WHEN, when);
        graph.connect(block.model(), TriggerBlock.EVENT, other.initialize.model(), VFXContext.FLOW_IN);
        return block;
    }

    /** Starts its particles with what the one that set them off has. */
    public VFXSystemBuilder inherit(String... attributes) {
        for (var attribute : attributes) start(InheritBlock.class).option(AttributeOption.ATTRIBUTE, attribute);
        return this;
    }

    /** Starts {@code attribute} with another one of the particle that set it off. */
    public VFXSystemBuilder inheritAs(String attribute, String from) {
        var source = graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, from)
                .option(GetAttributeNode.FROM, GetAttributeNode.SOURCE);
        var set = start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, attribute);
        graph.connect(source.model(), GetAttributeNode.VALUE, set.model(), "value");
        return this;
    }

    static Node node(NodeModel model) {
        return new Node(model);
    }
}
