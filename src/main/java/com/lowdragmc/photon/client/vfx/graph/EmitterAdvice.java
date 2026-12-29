package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.GraphLogger;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.block.AddToGridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FlipbookBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillInBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** What works as it is made and is hardly meant that way. Says nothing where it would have to guess. */
final class EmitterAdvice {
    /** Reached now and then even by what is counted out well. */
    private static final float SPARE = 1.05f;
    private static final float UNKNOWN = Float.NaN;
    /** Whoever lives this long is meant to fill all the room there is. */
    private static final float ENDLESS = 300;

    private final VFXGraph graph;
    private final GraphLogger logger;

    private EmitterAdvice(VFXGraph graph, GraphLogger logger) {
        this.graph = graph;
        this.logger = logger;
    }

    static void give(VFXGraph graph, GraphLogger logger) {
        var advice = new EmitterAdvice(graph, logger);
        for (var emitter : VFXOutline.of(graph).emitters()) {
            if (isOn(emitter.initialize())) advice.look(emitter);
        }
    }

    private static boolean isOn(AbstractNodeModel node) {
        return node.getState() != ModelState.DISABLED;
    }

    private static List<BlockNodeModel> blocks(ContextNodeModel section) {
        return section.getBlocks().stream().filter(EmitterAdvice::isOn).toList();
    }

    private void look(Emitter emitter) {
        var sections = new ArrayList<>(emitter.sections());
        sections.addAll(emitter.borrowed());
        sections.removeIf(section -> !isOn(section));
        // it may be there for what it does to others
        boolean acts = false;
        for (var section : sections) {
            for (var block : blocks(section)) {
                acts |= VFXGraph.nodeOf(block) instanceof AddToGridBlock;
                // only an output knows the sheet of a material
                if (VFXGraph.nodeOf(block) instanceof FlipbookBlock flipbook && !flipbook.countsFrames() && VFXContext.of(section) instanceof UpdateContext
                        && sections.stream().map(VFXContext::of).noneMatch(context -> context instanceof QuadOutputContext quad && quad.columns() * quad.rows() > 1)) {
                    logger.warning(Component.translatable("vfx.warn.no_frames"), block);
                }
                if (!TriggerBlock.is(block)) continue;
                acts = true;
                var event = ((NodeModel) block).getOutputsById().get(TriggerBlock.EVENT);
                if (event != null && !event.isConnected()) logger.warning(Component.translatable("vfx.warn.no_target"), block);
            }
            if (VFXContext.of(section) instanceof SpawnContext && !emitter.isGrid() && blocks(section).isEmpty()) {
                logger.warning(Component.translatable("vfx.warn.no_births"), section);
            }
        }
        boolean drawn = sections.stream().anyMatch(section -> VFXContext.of(section) instanceof OutputContext);
        if (!drawn && !acts && !isRead(emitter)) logger.warning(Component.translatable("vfx.warn.no_output"), emitter.initialize());
        if (!emitter.isGrid()) room(emitter, sections);
    }

    /** Whether something of the graph asks for its particles by its name. */
    private boolean isRead(Emitter emitter) {
        var name = emitter.name();
        if (name.isEmpty()) return false;
        for (var node : graph.graphModel.getNodeModels()) {
            if (node instanceof NodeModel model && reads(model, name)) return true;
            if (node instanceof ContextNodeModel context && context.getBlocks().stream().anyMatch(block -> reads((NodeModel) block, name))) return true;
        }
        return false;
    }

    private static boolean reads(NodeModel node, String name) {
        return name.equals(VFXContext.optionOf(node, SystemReference.SYSTEM, String.class, ""));
    }

    private void room(Emitter emitter, List<ContextNodeModel> sections) {
        float rate = 0, burst = 0, life = 1, spawning = Float.MAX_VALUE;
        for (var section : sections) {
            for (var block : blocks(section)) {
                switch (VFXGraph.nodeOf(block)) {
                    case SpawnRateBlock ignored -> rate += number(block, "rate");
                    case SpawnBurstBlock ignored -> burst = Math.max(burst, number(block, "count"));
                    // whoever of them dies early makes room
                    case KillBlock ignored -> rate = UNKNOWN;
                    case KillShapeBlock ignored -> rate = UNKNOWN;
                    case KillInBlocksBlock ignored -> rate = UNKNOWN;
                    case GroupBlock ignored -> rate = UNKNOWN;
                    case CustomBlock ignored -> rate = UNKNOWN;
                    case SetAttributeBlock ignored when setsLifetime(block) -> life = VFXContext.of(section) instanceof InitializeContext
                            && VFXContext.optionOf(block, Composition.OPTION, String.class, "").equals(Composition.OVERWRITE) ? lifetime(block) : UNKNOWN;
                    case null, default -> {
                    }
                }
            }
            if (!(VFXContext.of(section) instanceof SpawnContext)) continue;
            float lasts = number(section, SpawnContext.DURATION);
            if (!(lasts < 0)) spawning = Math.min(spawning, lasts);
        }
        // without a number for one of them the other still says enough
        float steady = life > ENDLESS ? UNKNOWN : rate * Math.min(life, spawning);
        float wanted = Float.isNaN(steady) ? burst : Float.isNaN(burst) ? steady : Math.max(burst, steady);
        int room = ((InitializeContext) VFXContext.of(emitter.initialize())).capacity();
        if (wanted > room * SPARE) logger.warning(Component.translatable("vfx.warn.no_room", Mth.ceil(wanted), room), emitter.initialize());
    }

    private static boolean setsLifetime(BlockNodeModel block) {
        return VFXGraph.nodeOf(block) instanceof SetAttributeBlock.Lifetime || "lifetime".equals(VFXContext.optionOf(block, AttributeOption.ATTRIBUTE, String.class, ""));
    }

    private static float lifetime(NodeModel block) {
        if (VFXContext.optionOf(block, SetAttributeBlock.RANDOM, String.class, SetAttributeBlock.OFF).equals(SetAttributeBlock.OFF)) return number(block, SetAttributeBlock.VALUE);
        return (number(block, SetAttributeBlock.A) + number(block, SetAttributeBlock.B)) / 2;
    }

    /** NaN for what is computed. */
    private static float number(NodeModel node, String input) {
        var port = node.getInputsById().get(input);
        if (port == null || port.isConnected() || port.getEmbeddedValue() == null) return UNKNOWN;
        return port.getEmbeddedValue().getValue() instanceof Number number ? number.floatValue() : UNKNOWN;
    }
}
