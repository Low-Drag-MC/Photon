package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode.ExpressionSpec;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode.PortSpec;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.BlockNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.IVFXReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.Reactions;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.InheritBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import com.lowdragmc.photon.client.vfx.render.VFXOutputSetting;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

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

    public VFXGraph graph() {
        return graph;
    }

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
        public Context called(String name) {
            super.called(name);
            return this;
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

        /** Only for outputs. */
        public Context look(Consumer<VFXOutputSetting> settings) {
            var setting = ((OutputContext) VFXContext.of(context)).look().copy();
            settings.accept(setting);
            return option(OutputContext.LOOK, new OutputLook(setting));
        }

        /** Only for outputs. Takes the place of all their materials. */
        public Context material(IMaterial material, BlendMode.Preset blend) {
            return option(OutputContext.LOOK, ((OutputContext) VFXContext.of(context)).look().with(material, blend));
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

    public VFXSystemBuilder capacity(int particles) {
        initialize.option(InitializeContext.CAPACITY, particles);
        return this;
    }

    /** Each birth brings a whole strip of {@code points} particles. */
    public VFXSystemBuilder strips(int most, int points) {
        initialize.option(InitializeContext.ARRANGED, InitializeContext.STRIPS).option(InitializeContext.MOST_STRIPS, most).option(InitializeContext.PER_STRIP, points);
        return this;
    }

    /** Its particles are the cells of a box about the object, {@code size} blocks large. Nothing spawns them. */
    public VFXSystemBuilder grid(int x, int y, int z, Vector3f size) {
        initialize.option(InitializeContext.ARRANGED, InitializeContext.GRID).option(InitializeContext.CELLS_X, x).option(InitializeContext.CELLS_Y, y)
                .option(InitializeContext.CELLS_Z, z).option(InitializeContext.GRID_SIZE, size);
        return this;
    }

    /** Has a grid keep the effect going, which it does not by itself. */
    public VFXSystemBuilder lasts(float seconds) {
        initialize.option(InitializeContext.LASTS, seconds);
        return this;
    }

    /** Away from the object: what the modules call local counts from here. */
    public VFXSystemBuilder at(Vector3f place, Vector3f turned) {
        VFXGraph.setInput(initialize.model(), InitializeContext.PLACE, place);
        VFXGraph.setInput(initialize.model(), InitializeContext.TURN, turned);
        return this;
    }

    /** Leaves its particles behind when the object moves. */
    public VFXSystemBuilder world() {
        initialize.option(InitializeContext.SPACE, VFXSpace.WORLD.id());
        return this;
    }

    /** Without a block here particles only come from triggers and events. */
    public Context spawner() {
        if (spawner == null) {
            spawner = context(SpawnContext.class);
            graph.flow(spawner.context, initialize.context);
        }
        return spawner;
    }

    /** Has some born whenever the game sends the effect {@code event}. */
    public VFXSystemBuilder on(String event) {
        var context = context(EventContext.class).option(EventContext.NAME, event);
        graph.flow(context.context, initialize.context);
        return this;
    }

    public Node spawn(Class<? extends BlockNode> block) {
        return spawner().block(block);
    }

    /** Runs once for every particle, when it is born. */
    public Node start(Class<? extends BlockNode> block) {
        return initialize.block(block);
    }

    /** What runs once for every particle, when it is born. */
    public Context starter() {
        return initialize;
    }

    /** What runs in each step. */
    public Context updater() {
        if (updater == null) {
            if (last != initialize) throw new IllegalStateException("The update comes before stages and outputs");
            updater = next(UpdateContext.class);
        }
        return updater;
    }

    /** For particles without an end of their own: they are gone so many seconds after the effect was told to end. */
    public VFXSystemBuilder leaves(float seconds) {
        updater().option(UpdateContext.LEAVES, seconds);
        return this;
    }

    /** The same without shrinking: they stay as they are until then, and what they look like has them come to an end. */
    public VFXSystemBuilder ends(float seconds) {
        updater().option(UpdateContext.SHRINKS, false);
        return leaves(seconds);
    }

    /** Runs in each step, before any {@link #stage stages}. */
    public Node update(Class<? extends BlockNode> block) {
        return updater().block(block);
    }

    /** Another round over all particles in each step. Add the outputs last. */
    public Context stage(int iterations) {
        return next(SimulationStageContext.class).option(SimulationStageContext.ITERATIONS, iterations);
    }

    public Context output(Class<? extends OutputContext> type) {
        if (updater == null && last == initialize) updater = next(UpdateContext.class);
        var output = context(type);
        graph.flow(last.context, output.context);
        return output;
    }

    /** @return the block, to say how many are born in {@code other} */
    public Node trigger(String when, VFXSystemBuilder other) {
        var block = update(TriggerBlock.class).option(TriggerBlock.WHEN, when);
        graph.connect(block.model(), TriggerBlock.EVENT, other.initialize.model(), VFXContext.FLOW_IN);
        return block;
    }

    /**
     * Has the effect do something, such as shaking the camera, and tells the code that listens to it.
     *
     * @return the block, to say how often or under which condition
     */
    public Node tells(String when, String event, IVFXReaction... reactions) {
        var told = context(OutputEventContext.class).option(OutputEventContext.NAME, event).option(OutputEventContext.REACTIONS, Reactions.of(reactions));
        var block = update(TriggerBlock.class).option(TriggerBlock.WHEN, when);
        graph.connect(block.model(), TriggerBlock.EVENT, told.model(), VFXContext.FLOW_IN);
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

    public static Node node(NodeModel model) {
        return new Node(model);
    }

    /**
     * What an expression or a block of code is, as it is saved.
     *
     * @param inputs as {@code name:TYPE}, with spaces between them; {@code outputs} likewise
     */
    public static String spec(String inputs, String outputs, String body) {
        return ExpressionNode.toJson(new ExpressionSpec(ports(inputs), ports(outputs), body));
    }

    private static List<PortSpec> ports(String list) {
        var ports = new ArrayList<PortSpec>();
        for (var port : list.isBlank() ? new String[0] : list.strip().split(" +")) ports.add(new PortSpec(port.substring(0, port.indexOf(':')), port.substring(port.indexOf(':') + 1)));
        return ports;
    }
}
