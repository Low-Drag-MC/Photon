package com.lowdragmc.photon.client.gameobject.emitter.vfx;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.ArrayConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.fx.FXErrors;
import com.lowdragmc.photon.client.fx.FXPreloader;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.EventReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.SoundReaction;
import com.lowdragmc.photon.client.shadergraph.GraphVariableOverrides;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.Problem;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.render.VFXOutputSetting;
import com.lowdragmc.photon.client.vfx.graph.gui.ParticleTable;
import com.lowdragmc.photon.client.vfx.render.VFXOutputSetting;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.gui.editor.OverriddenRow;
import dev.vfyjxf.taffy.style.AlignItems;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

@Getter
public class VFXConfig implements IConfigurable, IPersistedSerializable {
    // the pack exporter looks for this name
    @Persisted
    @Getter(lombok.AccessLevel.NONE)
    private IResourcePath vfxGraph = defaultGraph();
    @Setter
    @Configurable(name = "ParticleConfig.duration", tips = "photon.vfx.config.duration")
    @ConfigNumber(range = {1, Integer.MAX_VALUE})
    protected int duration = 100;
    @Setter
    @Configurable(name = "ParticleConfig.looping", tips = "photon.vfx.config.looping")
    protected boolean looping = true;
    @Setter
    @Configurable(name = "ParticleConfig.startDelay", tips = "photon.emitter.config.startDelay")
    @ConfigNumber(range = {0, Integer.MAX_VALUE})
    protected int startDelay = 0;
    @Setter
    @Configurable(name = "ParticleConfig.prewarm", tips = "photon.emitter.config.prewarm")
    @ConfigNumber(range = {0, Integer.MAX_VALUE})
    protected int prewarm = 0;
    @Setter
    @Configurable(name = "ParticleConfig.autoRandomSeed", tips = "photon.emitter.config.autoRandomSeed")
    protected boolean autoRandomSeed = true;
    @Setter
    @Configurable(name = "ParticleConfig.randomSeed", tips = "photon.emitter.config.randomSeed")
    @ConfigNumber(range = {0, 4294967295L}, wheel = 1, type = ConfigNumber.Type.LONG)
    protected long randomSeed = 0L;
    /** Steps of the simulation per second, 0 for one each frame. */
    @Setter
    @Configurable(name = "VFXConfig.stepRate", tips = "photon.vfx.config.stepRate")
    @ConfigNumber(range = {0, 240}, wheel = 10)
    protected float stepRate = 0;
    @Configurable(name = "RendererSetting.cull", subConfigurable = true, tips = "photon.emitter.config.renderer.cull")
    protected final VFXCull cull = new VFXCull();
    @Setter
    @Configurable(name = "VFXConfig.pauseUnseen", tips = "photon.vfx.config.pauseUnseen")
    protected boolean pauseUnseen = false;
    @Configurable(name = "VFXConfig.detail", subConfigurable = true, tips = "photon.vfx.config.detail")
    protected final DistanceDetail detail = new DistanceDetail();
    @Configurable(name = "VFXConfig.cache", subConfigurable = true, tips = "photon.vfx.config.cache")
    protected final CacheSetting cache = new CacheSetting(this);

    private final GraphVariableOverrides variables = new GraphVariableOverrides();
    /** By the output's node; one that is not in the graph right now is kept, it may come back. */
    private final Map<UUID, VFXOutputSetting> outputs = new LinkedHashMap<>();
    private final List<EventReaction> reactions = new ArrayList<>();
    /** Counts how often all of it was read again, which leaves editors with what is no longer in it. */
    @Getter(lombok.AccessLevel.NONE)
    private int revision;
    /** What its outputs were last made ready to draw, and what they are being made ready for. */
    @Nullable
    private VFXPrograms.Entry warm, warming;

    public static IResourcePath defaultGraph() {
        return VFXPresets.path(VFXPresets.FIRST);
    }

    /** Never null, though a path that was saved empty reads back as null. */
    public IResourcePath getGraph() {
        if (vfxGraph == null) vfxGraph = defaultGraph();
        return vfxGraph;
    }

    public void setGraph(@Nullable IResourcePath graph) {
        vfxGraph = graph == null ? defaultGraph() : graph;
    }

    /** This object's own settings, copied from the graph the first time; free to change. */
    public VFXOutputSetting output(CompiledVFX.Output output) {
        return outputs.computeIfAbsent(output.id(), key -> output.look().copy());
    }

    /** Not to be changed: it may be the graph's. */
    public VFXOutputSetting look(CompiledVFX.Output output) {
        var own = outputs.get(output.id());
        return own != null ? own : output.look().source();
    }

    // ---- saving ------------------------------------------------------------------------------

    @Override
    public Tag serializeAdditionalNBT(HolderLookup.@NotNull Provider provider) {
        var tag = new CompoundTag();
        if (!variables.isEmpty()) tag.put("variables", variables.save().copy());
        var saved = new CompoundTag();
        outputs.forEach((node, setting) -> saved.put(node.toString(), setting.serializeNBT(provider)));
        if (!saved.isEmpty()) tag.put("outputs", saved);
        if (!reactions.isEmpty()) {
            var list = new ListTag();
            for (var reaction : reactions) list.add(reaction.serializeNBT(provider));
            tag.put("reactions", list);
        }
        return tag;
    }

    @Override
    public void deserializeAdditionalNBT(Tag tag, HolderLookup.@NotNull Provider provider) {
        revision++;
        variables.clear();
        outputs.clear();
        reactions.clear();
        if (!(tag instanceof CompoundTag compound)) return;
        variables.load(compound.getCompound("variables"));
        var saved = compound.getCompound("outputs");
        for (var key : saved.getAllKeys()) {
            try {
                var setting = new VFXOutputSetting();
                setting.deserializeNBT(provider, saved.getCompound(key));
                outputs.put(UUID.fromString(key), setting);
            } catch (IllegalArgumentException ignored) {
                // not an output of ours
            }
        }
        for (var each : compound.getList("reactions", Tag.TAG_COMPOUND)) {
            var reaction = new EventReaction();
            reaction.deserializeNBT(provider, (CompoundTag) each);
            reactions.add(reaction);
        }
    }

    // ---- editing -----------------------------------------------------------------------------

    /** Whether all that {@code entry} is drawn with is there. If not, that is seen to beside the game, with an emitter {@code like} the one that waits. */
    boolean isWarm(VFXPrograms.Entry entry, Supplier<VFXEmitter> like) {
        if (entry == warm || VFXProgram.waits()) return true;
        if (entry != warming && !entry.isUnderWay()) {
            warming = entry;
            var emitter = like.get();
            FXPreloader.warm(context -> {
                emitter.preload(context);
                context.afterwards(emitter::release);
            });
        }
        return false;
    }

    void setWarm(@Nullable VFXPrograms.Entry entry) {
        warm = entry;
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        var graphRow = new GraphRow(this);
        father.addConfigurator(graphRow);

        var problems = new ConfiguratorGroup("photon.vfx.config.problems", false);
        var values = new ConfiguratorGroup("photon.shader_graph.variables", false);
        values.setTips("photon.shader_graph.variables.tip");
        father.addConfigurators(particlesRow(), problems, values);
        IConfigurable.super.buildConfigurator(father);
        var drawn = new ConfiguratorGroup("photon.vfx.config.outputs", false);
        drawn.setTips("photon.vfx.config.outputs.tips");
        var reacting = new ConfiguratorGroup("", false).hideTitle();
        father.addConfigurators(drawn, reacting);

        var shown = new VFXPrograms.Entry[1];
        var problemCount = new int[1];
        var shownRevision = new int[] {-1};
        Runnable sync = () -> {
            var entry = VFXPrograms.ask(getGraph());
            if (entry != null && entry.isUnderWay()) return;
            int count = entry == null ? 0 : entry.program().problems().size();
            if (shownRevision[0] != revision) {
                graphRow.show();
                reacting.removeAllConfigurators();
                reacting.addConfigurator(reactionList());
            } else if (entry == shown[0] && count == problemCount[0] && entry != null) {
                return;
            }
            shownRevision[0] = revision;
            shown[0] = entry;
            problemCount[0] = count;
            showProblems(problems, entry);
            showVariables(values, entry);
            showOutputs(drawn, entry);
            reacting.setDisplay(!reactions.isEmpty() || entry != null && !entry.program().compiled().outputEvents().isEmpty());
        };
        sync.run();
        father.addEventListener(UIEvents.TICK, event -> sync.run());
    }

    private Configurator particlesRow() {
        var row = new Configurator("photon.vfx.config.particles");
        row.setTips("photon.vfx.config.particles.tips");
        var table = new Button();
        table.setOnClick(event -> {
            var ui = event.currentElement.getModularUI();
            if (ui == null) return;
            var dialog = new Dialog().windowMode(event.x - 420, event.y, 420, 180);
            dialog.setAutoClose(false).setClickOutsideClose(false).allowInteraction();
            dialog.setTitle("photon.vfx.table");
            var close = new Button();
            close.setText("photon.vfx.table.close").setOnClick(click -> dialog.close());
            dialog.addContent(ParticleTable.of(() -> VFXEmitter.playing(this), () -> {
                var entry = VFXPrograms.get(getGraph());
                return entry == null ? null : entry.graph();
            })).addButton(close);
            dialog.show(ui);
        });
        table.layout(layout -> layout.alignSelf(AlignItems.CENTER));
        Runnable show = () -> {
            var instance = VFXEmitter.playing(this);
            table.setText(Component.translatable("photon.vfx.config.particles.count", instance == null ? 0 : instance.alive()));
        };
        show.run();
        row.addEventListener(UIEvents.TICK, event -> show.run());
        row.addInlineChild(table);
        return row;
    }

    private static List<Problem> problems(@Nullable VFXPrograms.Entry entry) {
        return entry == null ? List.of(new Problem(Component.translatable("photon.vfx.error.missing"), null)) : entry.program().problems();
    }

    void sayProblems(@Nullable VFXPrograms.Entry entry) {
        if (getGraph() == null) return;
        for (var problem : problems(entry)) {
            var node = entry == null || problem.node() == null ? null : entry.graph().graphModel.getModel(problem.node());
            var name = node instanceof AbstractNodeModel named ? named.getTitle() : null;
            FXErrors.say(getGraph(), name == null ? problem.text() : Component.empty().append(name).append(": ").append(problem.text()));
        }
    }

    private static void showProblems(ConfiguratorGroup group, @Nullable VFXPrograms.Entry entry) {
        group.removeAllConfigurators();
        var problems = problems(entry);
        for (var problem : problems) {
            group.addConfigurators(new Configurator().addInlineChild(new UIElement().layout(layout -> layout.height(14))
                    .style(style -> style.backgroundTexture(new TextTexture(problem.toString().lines().findFirst().orElse(""), 0xffff5555)))));
        }
        group.setDisplay(!problems.isEmpty());
    }

    private void showVariables(ConfiguratorGroup group, @Nullable VFXPrograms.Entry entry) {
        group.removeAllConfigurators();
        if (entry != null) {
            variables.reconcile(entry.graph());
            variables.buildConfigurators(group, entry.graph(),
                    entry.program().compiled()::uses, (name, value) -> { });
        }
        group.setDisplay(!group.getConfigurators().isEmpty());
    }

    private void showOutputs(ConfiguratorGroup group, @Nullable VFXPrograms.Entry entry) {
        group.removeAllConfigurators();
        if (entry == null) return;
        for (var system : entry.program().compiled().systems()) {
            for (var output : system.outputs()) {
                if (!output.shape().isDrawn()) continue;
                var row = new ConfiguratorGroup(output.name().isEmpty() ? label(output.shape()) : output.name(), false);
                var own = outputs.get(output.id());
                var edited = own != null ? own : output.look().copy();
                edited.buildConfigurator(row, output.shape(), output.mesh() != null);
                row.addEventListener(Configurator.CHANGE_EVENT, event -> outputs.putIfAbsent(output.id(), edited));
                OverriddenRow.attach(row, () -> outputs.containsKey(output.id()), () -> {
                    outputs.remove(output.id());
                    showOutputs(group, entry);
                    group.notifyChanges();
                });
                group.addConfigurators(row);
            }
        }
    }

    private ArrayConfiguratorGroup<EventReaction> reactionList() {
        var list = new ArrayConfiguratorGroup<>("photon.vfx.config.reactions", false, () -> reactions, (getter, setter) -> {
            var reaction = getter.get();
            var row = new ConfiguratorGroup(reaction.getEvent(), false);
            reaction.buildConfigurator(row);
            row.addEventListener(UIEvents.TICK, event -> {
                if (!row.getLabel().getString().equals(reaction.getEvent())) row.setLabel(reaction.getEvent());
            });
            return row;
        }, true);
        list.setTips("photon.vfx.config.reactions.tips");
        list.setAddDefault(() -> {
            var entry = VFXPrograms.get(getGraph());
            var events = entry == null ? List.<String>of()
                    : entry.program().compiled().outputEvents().stream().map(event -> event.name()).toList();
            return new EventReaction(events.isEmpty() ? "" : events.getFirst(), new SoundReaction());
        });
        list.setOnUpdate(changed -> {
            var kept = List.copyOf(changed);
            reactions.clear();
            reactions.addAll(kept);
        });
        return list;
    }

    private static String label(CompiledVFX.Shape shape) {
        return switch (shape) {
            case QUAD -> "vfx_output_quad";
            case MESH -> "vfx_output_mesh";
            case RIBBON -> "vfx_output_ribbon";
            case SURFACE -> "vfx_output_surface";
            case LIGHT -> "vfx_output_light";
            case HAZE -> "vfx_output_haze";
            case SMOKE -> "vfx_output_smoke";
            case LIQUID -> "vfx_output_liquid";
            case FEED -> "vfx_output_feed_smoke";
        };
    }
}
