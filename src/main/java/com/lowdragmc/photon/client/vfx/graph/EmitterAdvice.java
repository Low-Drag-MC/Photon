package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.graph.exec.EvaluationEnvironment;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.GraphLogger;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.IVariableNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.UIResourceMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BrokenModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.physics.RigidBodies;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.block.AddToGridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.FlipbookBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionPieceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.RigidBodyOptions;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.FeedSmokeContext;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshInfoNode;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/** What works as it is made and is hardly meant that way. Says nothing where it would have to guess. */
final class EmitterAdvice {
    /** Reached now and then even by what is counted out well. */
    private static final float SPARE = 1.05f;
    private static final float UNKNOWN = Float.NaN;
    /** That all particles together feed in a second, for something to be seen of it. */
    private static final float LEAST_SMOKE = 12;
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
        if (!RigidBodies.isSupported()) advice.rigidBodies();
    }

    /** Who asks for some where there never are any. */
    private void rigidBodies() {
        for (var node : graph.graphModel.getNodeModels()) {
            if (node == null || !isOn(node)) continue;
            var asking = node instanceof ContextNodeModel section ? Stream.concat(Stream.of(section), blocks(section).stream()) : Stream.of(node);
            asking.filter(RigidBodyOptions::areIn).forEach(each -> logger.warning(Component.translatable("vfx.warn.no_rigid_bodies"), each));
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
            if (VFXContext.of(section) instanceof OutputContext output && output.shape().isDrawn() && isOpaqueWithoutDepth(output)) {
                logger.warning(Component.translatable("vfx.warn.no_depth"), section).fix(Component.translatable("vfx.fix.depth"), () -> writeDepth((NodeModel) section, output));
            }
            if (VFXContext.of(section) instanceof OutputContext output && output.shape().isDrawn()) fading(emitter, section, output);
            if (VFXContext.of(section) instanceof SpawnContext && !emitter.isGrid() && blocks(section).isEmpty()) {
                logger.warning(Component.translatable("vfx.warn.no_births"), section);
                for (var births : List.of(new SpawnRateBlock(), new SpawnBurstBlock())) logger.fix(births.getDisplayName(), () -> graph.addBlock(section, births.getClass()));
            }
        }
        boolean drawn = sections.stream().anyMatch(section -> VFXContext.of(section) instanceof OutputContext);
        if (!drawn && !acts && !isRead(emitter)) {
            logger.warning(Component.translatable("vfx.warn.no_output"), emitter.initialize())
                    .fix(Component.translatable("vfx.fix.output"), () -> OutputContext.dress(new VFXEdits(graph).add(emitter, QuadOutputContext.class)));
        }
        if (emitter.isGrid()) return;
        room(emitter, sections);
        pieces(emitter, sections);
    }

    private static boolean isOpaqueWithoutDepth(OutputContext output) {
        return output.look().source().getMaterials().stream().anyMatch(EmitterAdvice::isOpaqueWithoutDepth);
    }

    private static boolean isOpaqueWithoutDepth(MaterialSetting slot) {
        return BlendMode.Preset.of(slot.getEffectiveBlendMode()) == BlendMode.Preset.OPAQUE && slot.isEffectiveDepthTest() && !slot.isEffectiveDepthMask();
    }

    /** Whether particles are to fade that a material shows all or nothing of. */
    private void fading(Emitter emitter, ContextNodeModel section, OutputContext output) {
        if (output.look().source().getMaterials().stream().anyMatch(slot -> !ignoresAlpha(slot))) return;
        var fades = Stream.of(List.of(section), emitter.updates()).flatMap(List::stream).filter(EmitterAdvice::isOn).flatMap(each -> blocks(each).stream())
                .filter(block -> VFXGraph.nodeOf(block) instanceof SetAttributeBlock.Alpha
                        || (VFXGraph.nodeOf(block) instanceof AttributeOverLifeBlock || VFXGraph.nodeOf(block) instanceof SetAttributeBlock.Any) && AttributeOption.of(block) == VFXAttributes.ALPHA)
                .findFirst();
        if (fades.isEmpty()) return;
        var node = (NodeModel) section;
        logger.warning(Component.translatable("vfx.warn.opaque_alpha"), fades.get());
        if (output.shape() == CompiledVFX.Shape.MESH) {
            logger.fix(Component.translatable("vfx.fix.dissolve"), () -> VFXGraph.setOption(node, OutputContext.LOOK,
                    output.look().with(MaterialLibrary.get("surface:dissolve"), BlendMode.Preset.OPAQUE)));
        }
        logger.fix(Component.translatable("vfx.fix.see_through"), () -> {
            var setting = output.look().copy();
            for (var slot : setting.getMaterials()) slot.setRenderStateSource(MaterialSetting.RenderStateSource.CUSTOM).setBlend(BlendMode.Preset.ALPHA.create());
            VFXGraph.setOption(node, OutputContext.LOOK, new OutputLook(setting));
        });
    }

    private static boolean ignoresAlpha(MaterialSetting slot) {
        var material = slot.getMaterial() instanceof UIResourceMaterial link ? link.getInternalMaterial() : slot.getMaterial();
        return BlendMode.Preset.of(slot.getEffectiveBlendMode()) == BlendMode.Preset.OPAQUE
                && (material instanceof TextureMaterial || material instanceof KilaMaterial kila && !kila.followsAlpha());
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

    /** Whether what feeds smoke is enough to be seen; one particle easily takes the numbers that are right for dozens. */
    private void smoke(Emitter emitter, List<ContextNodeModel> sections, float alive) {
        if (isFed(emitter)) return;
        for (var section : sections) {
            var rate = VFXContext.of(section) instanceof SmokeOutputContext && section instanceof NodeModel node ? node.getInputsById().get("smokeRate") : null;
            if (rate == null) continue;
            float each = number(section, "smokeRate"), clears = number(section, "clearRate");
            if (!(each > 0 && clears == 0 && alive > 0 && each * alive < LEAST_SMOKE)) continue;
            float enough = round(3 * LEAST_SMOKE / alive);
            logger.warning(Component.translatable("vfx.warn.thin_smoke", Mth.ceil(alive)), section)
                    .fix(Component.translatable("vfx.fix.smoke", Mth.ceil(enough)), () -> VFXGraph.setInput(section, "smokeRate", enough));
        }
    }

    /** Whether others may add to its smoke. */
    private boolean isFed(Emitter emitter) {
        return graph.graphModel.getNodeModels().stream().anyMatch(node -> node instanceof ContextNodeModel section && isOn(section)
                && VFXContext.of(section) instanceof FeedSmokeContext feed && (feed.system().isEmpty() || feed.system().equals(emitter.name())));
    }

    private void room(Emitter emitter, List<ContextNodeModel> sections) {
        float rate = 0, burst = 0, life = 1;
        for (var section : sections) {
            for (var block : blocks(section)) {
                switch (VFXGraph.nodeOf(block)) {
                    case SpawnRateBlock ignored -> rate += number(block, "rate");
                    case SpawnBurstBlock ignored -> burst = Math.max(burst, number(block, "count"));
                    case SetAttributeBlock ignored when EmitterTiming.setsLifetime(block) -> life = VFXContext.of(section) instanceof InitializeContext
                            && VFXContext.optionOf(block, Composition.OPTION, String.class, "").equals(Composition.OVERWRITE) ? lifetime(block) : UNKNOWN;
                    // whoever of them dies early makes room
                    case VFXBlock module when module.mayEnd() -> rate = UNKNOWN;
                    case null, default -> {
                    }
                }
            }
        }
        float spawning = 0;
        for (var timing : EmitterTiming.of(emitter)) spawning = Math.max(spawning, timing.within(life));
        // without a number for one of them the other still says enough
        float steady = life > ENDLESS ? UNKNOWN : rate * spawning;
        float wanted = Float.isNaN(steady) ? burst : Float.isNaN(burst) ? steady : Math.max(burst, steady);
        smoke(emitter, sections, wanted);
        int room = ((InitializeContext) VFXContext.of(emitter.initialize())).capacity();
        if (wanted > room * SPARE) {
            logger.warning(Component.translatable("vfx.warn.no_room", Mth.ceil(wanted), room), emitter.initialize());
            makeRoom(emitter, round(wanted));
        }
    }

    /** Whether each piece of a mesh has a particle, as far as the numbers are plain. */
    private void pieces(Emitter emitter, List<ContextNodeModel> sections) {
        var blocks = sections.stream().flatMap(section -> blocks(section).stream()).toList();
        var place = blocks.stream().filter(block -> VFXGraph.nodeOf(block) instanceof PositionPieceBlock pieces && pieces.isInTurn()).findFirst().orElse(null);
        if (place == null || !(mesh(place) instanceof BrokenModelSource broken)) return;
        int room = ((InitializeContext) VFXContext.of(emitter.initialize())).capacity();
        if (broken.pieces() > room) {
            logger.warning(Component.translatable("vfx.warn.no_room_for_pieces", broken.pieces(), room), emitter.initialize());
            makeRoom(emitter, broken.pieces());
            return;
        }
        var births = sections.stream().filter(section -> VFXContext.of(section) instanceof SpawnContext).flatMap(section -> blocks(section).stream()).toList();
        if (births.size() != 1 || !(VFXGraph.nodeOf(births.getFirst()) instanceof SpawnBurstBlock)) return;
        float count = number(births.getFirst(), "count");
        if (count < broken.pieces()) {
            logger.warning(Component.translatable("vfx.warn.few_pieces", broken.pieces(), Mth.floor(count)), births.getFirst())
                    .fix(Component.translatable("vfx.fix.pieces"), () -> countPieces(place, births.getFirst()));
        }
    }

    // ---- what mends it -----------------------------------------------------------------------

    /** For what was logged last. */
    private void makeRoom(Emitter emitter, int wanted) {
        var start = (InitializeContext) VFXContext.of(emitter.initialize());
        if (start.perStrip() > 0 || wanted > InitializeContext.MAX_CAPACITY) return;
        logger.fix(Component.translatable("vfx.fix.room", wanted), () -> VFXGraph.setOption(emitter.initialize(), InitializeContext.CAPACITY, wanted));
    }

    /** Two digits are enough to say how many. */
    private static int round(float number) {
        int step = 1;
        while (number / step > 100) step *= 10;
        return Mth.ceil(number / step) * step;
    }

    private static void writeDepth(NodeModel section, OutputContext output) {
        var setting = output.look().copy();
        for (var slot : setting.getMaterials()) {
            if (isOpaqueWithoutDepth(slot)) slot.setDepthMask(true);
        }
        VFXGraph.setOption(section, OutputContext.LOOK, new OutputLook(setting));
    }

    private void countPieces(NodeModel place, NodeModel births) {
        var info = graph.addNode(MeshInfoNode.class, births.getPosition().x - 300, births.getPosition().y);
        if (place.getInputsById().get("mesh").getFirstConnectedPort() instanceof PortModel source) graph.graphModel.createWire(info.getInputsById().get("mesh"), source);
        else VFXGraph.setInput(info, "mesh", place.getInputsById().get("mesh").getEmbeddedValue().getValue());
        graph.connect(info, MeshInfoNode.PIECES, births, "count");
    }

    @Nullable
    private static IModelSource mesh(NodeModel node) {
        var port = node.getInputsById().get("mesh");
        if (port == null) return null;
        Object value = null;
        if (!port.isConnected()) value = port.getEmbeddedValue() == null ? null : port.getEmbeddedValue().getValue();
        else if (port.getFirstConnectedPort() instanceof PortModel source && source.getNodeModel() instanceof IVariableNode variable && variable.getVariable() != null) {
            value = EvaluationEnvironment.defaultValueOf(variable.getVariable());
        }
        return value instanceof MeshValue mesh ? mesh.source() : null;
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
