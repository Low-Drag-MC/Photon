package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.kilagraph.graph.util.KGGraphView;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.configurator.EditAction;
import com.lowdragmc.lowdraglib2.editor.ClipboardManager;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.editor.ui.Editor;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.texture.SDFRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.utils.HistoryStack;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.GraphLogger;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.SubgraphRegistry;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.DockSlot;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphChangeset;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphPanel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.IGraphTool;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.ModelElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.WireElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.command.GraphCommands;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.command.IGraphCommand;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.BlockLibraryItem;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.NodeElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ChangeHintList;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ContextualMenuHelpers;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.GraphElementModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.IMovable;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.Model;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.graph.CustomGraphModelImpl;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.graph.GraphModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ICustomNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.wire.WireModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.wire.WireReroutePointModel;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXConfig;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.EmitterTemplates;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXGraphModel;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.FeedSmokeContext;
import com.lowdragmc.photon.client.vfx.graph.context.HazeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.LiquidOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups.Group;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import com.lowdragmc.photon.client.vfx.graph.gui.handle.Handles;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance.Parent;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.resource.GraphLibrary;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector4f;
import org.lwjgl.glfw.GLFW;

/**
 * The editor of a VFX graph. It shows the emitters as cards with their sections and modules; what one module computes
 * has a canvas of its own, which {@link #open} leads to. What is there plays beside it without being saved.
 */
public class VFXGraphView extends KGGraphView {
    /** Ticks without a change before the graph is built again: dragging a number changes it every frame. */
    private static final int SETTLED = 5;
    private static final int UNDOS = 60;
    private static final float PARAMETERS_WIDTH = 230;
    /** Pixels of the screen a line of text has at least when something is fitted in. */
    private static final float LEGIBLE = 13, LEGIBLE_IN_CANVAS = 10;
    /** Left free around a card that is brought into sight. */
    private static final float EDGE = 12;
    /** Below this there is no room for panels on both sides. */
    private static final float NARROW = 700;
    /** What the bar with the problems takes at the bottom. */
    private static final float WARNING_BAR = 27;

    @Getter
    private final VFXPreviewTool previewTool = new VFXPreviewTool();
    @Getter
    private final ParticleTable particleTable = ParticleTable.of(previewTool::instance, this::vfx);
    private boolean tableShown, warned;
    private final Button table = new Button();
    @Getter
    private final TimingTool timingTool = new TimingTool(this);
    private boolean timingShown;
    private final Button timing = new Button();
    final EmitterParents parents = new EmitterParents(this);
    final VFXParameters parameters = new VFXParameters(this);
    private final UIElement tools = EditorParts.row(14);
    private final CanvasPath path = new CanvasPath(this);
    private final Label hint = EditorParts.text(Component.empty(), EditorParts.FAINT);
    /** What to do where there is nothing. */
    private final UIElement beginning = new UIElement();
    @Nullable
    private UUID chosen;
    /** The rows whose settings are shown in their cards. */
    private final Set<UUID> unfolded = new HashSet<>();
    final SettingRows cardSettings = new SettingRows(this, new HashMap<>());

    /** Where the graph is saved, when it is shown in place of another one. */
    @Nullable
    private IResourcePath source;
    @Nullable
    private VFXOutline outline;
    /** Of the graph as the log was written about it. */
    @Nullable
    private VFXOutline told;
    private final Map<AbstractNodeModel, List<GraphLogger.Entry>> problems = new HashMap<>();
    /** The module, section or shared computation whose nodes are on the canvas; null for the emitters. */
    @Nullable
    private UUID place;
    /** Nodes nothing used when the canvas was opened: they are not about what is worked on there. */
    private final Set<UUID> strangers = new HashSet<>();
    /** The one emitter that plays. */
    @Nullable
    private UUID alone;
    private List<Object> shape = List.of();
    private boolean stale;
    /** Whether everything is to be brought into view, once it has its size. */
    private boolean fitting;
    /** Whether the place that is shown was just opened, so that no sight of it is to be kept. */
    private boolean arrived;
    @Nullable
    private List<?> roomFor;
    /** The scale nothing is fitted in below. */
    private float smallest;
    /** What is to come into sight then instead. */
    @Nullable
    private UUID sought;
    @Nullable
    private float[] left;
    /** What is seen since everything was brought into view, as long as nobody moves the canvas. */
    @Nullable
    private float[] fitted;
    /** Whether the variables were unfolded a tick ago. */
    private boolean variablesOpen;
    /** Ticks until the graph is built; below zero when there is nothing new. */
    private int building = -1;
    /** Whether the modules that use a group are to follow it once nobody is typing. */
    private boolean behind;
    /** Enter was pressed since the last tick: what is in a field is meant as it is. */
    private boolean entered;
    /** The graph as the last step of the history has it. */
    @Nullable
    private CompoundTag recorded;
    /** The next one to play, as long as it is being built. */
    @Nullable
    private VFXPrograms.Entry underWay;
    /** Ticks until values someone is changing are handed on again; below zero once more than values has changed. */
    private int untilTuned;
    /** Whether what plays has other values than it began with. */
    private boolean tuned;
    /** Whether something may have changed since then, and in which gesture. */
    private boolean touched;
    private long gesture;
    /** Loaded before this was on a screen. The editor loads it once more as soon as it is, all of it in the same frame. */
    @Nullable
    private Graph loadedApart;
    /** Until the frame after it was loaded, which looks for what is wrong with it: the one that shows it is long enough. */
    private boolean opening;
    private boolean assembling;
    /** The frame of the last tick. */
    private int lastWork;
    /** What was built last. */
    @Nullable
    private CompoundTag played;

    public VFXGraphView() {
        historyStack = new HistoryStack() {
            @Override
            public void undo() {
                record();
                super.undo();
                if (getModularUI() != null) getModularUI().nextGesture();
            }

            @Override
            public void redo() {
                record();
                super.redo();
                if (getModularUI() != null) getModularUI().nextGesture();
            }
        };
        historyStack.setMaxHistoryCount(UNDOS);
        var previewPanel = new GraphPanel(this, previewTool);
        Style.defaultPipeline(previewPanel.getLayout(), layout -> layout.width(PARAMETERS_WIDTH));
        getPanelLayer().addChild(previewPanel);
        dockManager.register(previewPanel, DockSlot.BOTTOM_RIGHT);
        var corner = dockManager.getCornerPanel(DockSlot.BOTTOM_RIGHT);
        if (corner != null) {
            corner.selectTool(previewTool);
            corner.addEventListener(UIEvents.LAYOUT_CHANGED, event -> arrangePanels());
            Style.defaultPipeline(corner.getLayout(), layout -> layout.width(PARAMETERS_WIDTH));
        }
        var tablePanel = new GraphPanel(this, particleTable).addTool(timingTool);
        getPanelLayer().addChild(tablePanel);
        dockManager.register(tablePanel, DockSlot.BOTTOM_LEFT);
        showTable(false);
        showTiming(false);
        var parametersPanel = dockManager.getCornerPanel(DockSlot.TOP_RIGHT);
        if (parametersPanel != null) Style.defaultPipeline(parametersPanel.getLayout(), layout -> layout.width(PARAMETERS_WIDTH).height(260));
        tools.addClass("__vfx-editor_tools__");
        Style.defaultPipeline(tools.getLayout(), layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(2));
        layHeader();
        hint.addClasses("__vfx-editor_hint__", "__vfx-editor_faint__").setAllowHitTest(false);
        Style.defaultPipeline(hint.getLayout(), layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(4).heightAuto().paddingHorizontal(4).paddingVertical(2));
        Style.defaultPipeline(hint.getStyle(), style -> style.background(new SDFRectTexture().setRadius(2).setColor(0xD0141519)));
        Style.defaultPipeline(hint.getTextStyle(), style -> style.fontSize(8).textWrap(TextWrap.WRAP).adaptiveWidth(false).adaptiveHeight(true));
        canvas.addChildAt(hint, 1);
        beginning.addClass("__vfx-editor_beginning__");
        beginning.addChildren(EditorParts.text(Component.translatable("photon.vfx.editor.empty"), EditorParts.FAINT),
                tool("photon.vfx.editor.add_emitter", event -> newEmitter(event.x, event.y, this::middle)));
        Style.defaultPipeline(beginning.getLayout(), layout -> layout.positionType(TaffyPosition.ABSOLUTE).leftPercent(30).widthPercent(40).topPercent(38).height(30)
                .alignItems(AlignItems.CENTER).gapAll(4));
        canvas.addChildAt(beginning, 1);
        graphView.addEventListener(UIEvents.LAYOUT_CHANGED, event -> arrangePanels());
        // a shader function or a module group of the library was opened in place of it, or is saved somewhere else
        SubgraphRegistry.Listener library = path -> playAnew();
        addEventListener(UIEvents.KEY_DOWN, event -> entered |= event.keyCode == GLFW.GLFW_KEY_ENTER || event.keyCode == GLFW.GLFW_KEY_KP_ENTER, true);
        addEventListener(UIEvents.ADDED, event -> {
            SubgraphRegistry.INSTANCE.registerListener(library);
            playAnew();
            path.renew();
        });
        addEventListener(UIEvents.REMOVED, event -> SubgraphRegistry.INSTANCE.unregisterListener(library));
    }

    /** What there is to do on the left, where one is in the middle, what is shown on the right. Only the middle gives way. */
    private void layHeader() {
        var sides = List.of(header.getChildren().getFirst(), header.getChildren().getLast());
        for (var side : sides) Style.defaultPipeline(side.getLayout(), layout -> layout.flexAuto().flexGrow(1).flexShrink(0).flexBasisAuto());
        sides.getFirst().addChild(tools);
        header.addChildAt(path, header.getChildren().size() - 1);
        shows(table, "__vfx-editor_table-button__", PhotonIcons.TABLE, "photon.vfx.table").setOnClick(event -> showTable(!tableShown));
        shows(timing, "__vfx-editor_timing-button__", PhotonIcons.TIMING, "photon.vfx.timing").setOnClick(event -> showTiming(!timingShown));
        sides.getLast().addChildAt(table, 0);
        sides.getLast().addChildAt(timing, 0);
    }

    private static Button shows(Button button, String type, IGuiTexture icon, String text) {
        button.noText().addClass(type);
        button.addChild(EditorParts.glyph(icon, 10));
        Style.defaultPipeline(button.getLayout(), layout -> layout.width(14).heightPercent(100));
        Style.defaultPipeline(button.getStyle(), style -> style.tooltips(text, text + ".tips"));
        return button;
    }

    /** The panels take what room there is, until someone gives them another size. */
    private void arrangePanels() {
        var parameters = dockManager.getCornerPanel(DockSlot.TOP_RIGHT);
        var preview = dockManager.getCornerPanel(DockSlot.BOTTOM_RIGHT);
        float width = canvas.getSizeWidth();
        if (width <= 0) return;
        for (var panel : new GraphPanel[]{parameters, preview}) {
            if (panel != null) Style.defaultPipeline(panel.getLayout(), layout -> layout.width(Mth.clamp(width * 0.34f, 150, PARAMETERS_WIDTH)));
        }
        var rows = dockManager.getPanel(particleTable);
        if (rows != null && rows.getTools().stream().allMatch(tool -> tool == particleTable || tool == timingTool)) {
            Style.defaultPipeline(rows.getLayout(), layout -> layout.width(Mth.clamp(width - PARAMETERS_WIDTH - 20, 200, 460)).height(130));
        }
        foldVariables(width >= NARROW);
        if (preview != null && canvas.getSizeHeight() > 0) {
            Style.defaultPipeline(preview.getLayout(), layout -> layout.height(Mth.clamp(canvas.getSizeHeight() * 0.45f, 110, 420)));
        }
        if (parameters == null || preview == null || parameters.isCollapsed()) return;
        float height = canvas.getSizeHeight() - (preview.isDisplayed() ? preview.getSizeHeight() : 0) - 4;
        if (height > 100) Style.defaultPipeline(parameters.getLayout(), layout -> layout.height(height));
    }

    /** They are open where there are any and room for them, until someone puts the panels elsewhere. */
    private void foldVariables(boolean wide) {
        if (getGraph() == null) return;
        var room = List.of(getGraph().graphModel.getUid(), wide);
        var variables = dockManager.getCornerPanel(DockSlot.TOP_LEFT);
        if (room.equals(roomFor) || variables == null) return;
        roomFor = room;
        boolean folded = !wide || getGraph().graphModel.getGraphVariableModels().isEmpty();
        if (arePanelsArranged() || variables.isCollapsed() == folded) return;
        variables.setCollapsed(folded);
        fitting = true;
    }

    @Override
    public GraphView loadGraph(@Nullable Graph graph) {
        boolean there = getModularUI() != null, same = there && graph != null && graph == loadedApart;
        loadedApart = there ? null : graph;
        if (same) return this;
        outline = null;
        place = null;
        alone = null;
        left = null;
        played = null;
        underWay = null;
        tuned = false;
        previewTool.setBuilding(false);
        recorded = null;
        opening = graph instanceof VFXGraph;
        lastWork = VFXScheduler.frames();
        if (graph instanceof VFXGraph loaded) {
            new Inheritance(loaded).sync();
            new GroupEdits(loaded).sync();
        }
        super.loadGraph(graph);
        // a shader function opened from here has nothing to play
        boolean plays = graph instanceof VFXGraph;
        dockManager.setToolShown(previewTool, plays);
        if (plays) previewTool.load(model().getPreview(), model().getPicture());
        // the other preview is of colours, for the shader functions
        dockManager.setToolShown(preview, !plays);
        showTable(tableShown);
        showTiming(timingShown);
        table.setDisplay(plays);
        timing.setDisplay(plays);
        building = plays ? 0 : -1;
        fitting = plays;
        sought = null;
        showTools();
        arrangePanels();
        return this;
    }

    public void showTable(boolean shown) {
        tableShown = shown;
        show(particleTable, shown);
    }

    public void showTiming(boolean shown) {
        timingShown = shown;
        show(timingTool, shown);
    }

    /** For one that {@code input} is to get, which is not to end up behind them. */
    void showVariables(PortModel input) {
        var panel = dockManager.getPanel(blackboard);
        if (panel == null || !panel.isCollapsed()) return;
        panel.setCollapsed(false);
        var node = (AbstractNodeModel) input.getNodeModel();
        var emitter = getPlace() == null ? emitterOf(outline().placeOf(node)) : null;
        bring(emitter == null ? node : emitter.initialize());
    }

    private void show(IGraphTool tool, boolean shown) {
        dockManager.setToolShown(tool, shown && vfx() != null);
        var panel = dockManager.getPanel(tool);
        if (shown && panel != null) panel.selectTool(tool);
    }

    @Override
    public void resetPanels() {
        super.resetPanels();
        roomFor = null;
        arrangePanels();
    }

    @Nullable
    VFXGraph vfx() {
        return getGraph() instanceof VFXGraph graph ? graph : null;
    }

    // ---- what there is -----------------------------------------------------------------------

    VFXOutline outline() {
        if (outline == null) outline = VFXOutline.of(vfx());
        return outline;
    }

    @Nullable
    Model model(UUID uid) {
        return getGraph() == null ? null : getGraph().graphModel.getModel(uid);
    }

    @Nullable
    public AbstractNodeModel getPlace() {
        return place != null && model(place) instanceof AbstractNodeModel node ? node : null;
    }

    @Nullable
    Emitter emitterOf(AbstractNodeModel node) {
        return emitterOf(outline(), node);
    }

    @Nullable
    private static Emitter emitterOf(VFXOutline outline, AbstractNodeModel node) {
        var section = node instanceof BlockNodeModel block ? block.getContextNodeModel() : node;
        for (var emitter : outline.emitters()) {
            if (emitter.sections().contains(section)) return emitter;
        }
        return null;
    }

    /** The one whose modules use {@code node}, or that it is in. */
    @Nullable
    Group groupOf(AbstractNodeModel node) {
        var card = outline().cardOf(node);
        return isGroup(card) ? new Group(null, vfx(), card) : null;
    }

    private static boolean isGroup(@Nullable ContextNodeModel section) {
        return VFXContext.of(section) instanceof GroupContext;
    }

    Component nameOf(Emitter emitter) {
        return EditorParts.nameOf(emitter, outline().emitters().indexOf(emitter));
    }

    /** What a variable for {@code input} is called: whose it is as well, when there are several emitters. */
    String ownedName(PortModel input) {
        var name = input.getDisplayName().getString();
        var emitter = emitterOf(outline().placeOf((AbstractNodeModel) input.getNodeModel()));
        return emitter == null || outline().emitters().size() < 2 ? name : nameOf(emitter).getString() + " " + name;
    }

    Component ownerOf(ContextNodeModel section) {
        var emitter = emitterOf(section);
        return emitter == null ? Component.empty() : nameOf(emitter);
    }

    boolean isShared(AbstractNodeModel node) {
        return outline().placeOf(node) == node && !(node instanceof BlockNodeModel) && !(node instanceof ContextNodeModel);
    }

    @Nullable
    GraphLogger.Level problemOf(AbstractNodeModel node) {
        var found = problems.get(node);
        return found == null ? null : found.getFirst().level();
    }

    /** The worst first. Those of a computation are with what it is shown at. */
    List<GraphLogger.Entry> problemsOf(AbstractNodeModel node) {
        return problems.getOrDefault(node, List.of());
    }

    @Override
    public void refreshGraphLogger() {
        if (opening) return;
        told = vfx() == null ? null : VFXOutline.of(vfx());
        super.refreshGraphLogger();
        touched = true;
        gesture = gesture();
        warned = canvas.getChildren().stream().anyMatch(child -> child.hasClass("__node-graph-view_log-footer__") && child.isDisplayed());
        Style.defaultPipeline(hint.getLayout(), layout -> layout.bottom(warned ? WARNING_BAR : 3));
        problems.clear();
        if (vfx() == null) return;
        building = SETTLED;
        for (var node : vfx().graphModel.getNodeModels()) {
            if (node != null) problem(node, told);
            if (node instanceof ContextNodeModel context) context.getBlocks().forEach(block -> problem(block, told));
        }
    }

    private void problem(AbstractNodeModel node, VFXOutline outline) {
        var logged = getLogged(node);
        if (logged.isEmpty()) return;
        var found = problems.computeIfAbsent(outline.placeOf(node), at -> new ArrayList<>());
        found.addAll(logged);
        found.sort(Comparator.comparing(GraphLogger.Entry::level));
    }

    // ---- what is shown -----------------------------------------------------------------------

    @Override
    protected void buildUITree(GraphModel model) {
        if (vfx() == null) {
            super.buildUITree(model);
            return;
        }
        model.getCurrentGraphChangeDescription().clear();
        outline = null;
        if (place != null && getPlace() == null) {
            place = null;
            restoreSight();
        }
        assembling = true;
        try {
            if (place == null) showEmitters();
            else showComputation(getPlace());
        } finally {
            assembling = false;
        }
        shape = shape();
        refreshRows();
        blackboard.doCompleteUpdate();
    }

    /** All rows are brought up to date once everything is there. */
    boolean isAssembling() {
        return assembling;
    }

    private void put(ModelElement element) {
        if (addElement(element)) element.doCompleteUpdate();
    }

    private void showEmitters() {
        var model = vfx().graphModel;
        var shared = outline().shared();
        for (var emitter : outline().emitters()) put(new CardElement(this, emitter, shared.of(emitter.initialize())));
        for (var context : outline().loose()) put(new CardElement(this, context, shared.of(context)));
        if (!shared.common().isEmpty() || !shared.unused().isEmpty()) {
            var card = new SharedCard(this, shared.common(), shared.unused());
            put(card);
            float x = Float.MAX_VALUE, y = Float.MAX_VALUE;
            for (var node : model.getNodeModels()) {
                if (!(node instanceof ContextNodeModel) || getModelElement(node) == null) continue;
                x = Math.min(x, node.getPosition().x);
                y = Math.min(y, node.getPosition().y);
            }
            card.place(x == Float.MAX_VALUE ? 0 : x, (y == Float.MAX_VALUE ? 0 : y) - VFXArrangement.CARD_GAP);
        }
        for (var note : model.getStickyNoteModels()) createAndAddModelElement(note);
        for (var wire : model.getWireModels()) {
            if (wire != null && VFXEdits.isTrigger(wire) && getModelElement(wire.getFromPort()) != null && getModelElement(wire.getToPort()) != null) {
                put(new TriggerWire(wire));
            }
        }
        for (var placemat : model.getPlacematModels()) createAndAddModelElement(placemat);
    }

    /** What is there already and stays keeps its element: nothing blinks, and nobody loses what they are typing. */
    private void showComputation(AbstractNodeModel place) {
        var nodes = nodesAt(place);
        var sources = new LinkedHashSet<>(outline().sharedBy(place));
        for (var node : nodes) {
            if (outline().placeOf(node) == node) sources.addAll(outline().sharedBy(node));
        }
        nodes.forEach(sources::remove);
        boolean module = place instanceof BlockNodeModel || place instanceof ContextNodeModel;
        removeAllBut(element -> element instanceof PlacedElement placed ? placed.isSource() ? sources.contains(placed.getModel()) : placed.getModel() == place
                : nodes.contains(element.getModel()) || !module && element.getModel() == place);
        float left = Float.MAX_VALUE, right = -Float.MAX_VALUE, top = Float.MAX_VALUE;
        for (var node : nodes) {
            createAndAddModelElement(node);
            left = Math.min(left, node.getPosition().x);
            right = Math.max(right, node.getPosition().x + VFXArrangement.width(node));
            top = Math.min(top, node.getPosition().y);
        }
        if (nodes.isEmpty()) {
            left = right = -VFXArrangement.NODE_GAP;
            top = 0;
        }
        if (module) place((NodeModel) place, false, new Vector2f(right + VFXArrangement.NODE_GAP, top));
        else createAndAddModelElement(place);
        for (var source : sources) {
            place((NodeModel) source, true, new Vector2f(left - VFXArrangement.width(source) - VFXArrangement.NODE_GAP / 2, top));
            top += PlacedElement.sourceHeight((NodeModel) source) + 12;
        }
        // before the wires, which follow them
        for (var bend : vfx().graphModel.getWireReroutePointModels()) {
            if (bend != null && bend.getSourcePort() != null && getModelElement(bend.getSourcePort()) != null) createAndAddModelElement(bend);
        }
        for (var wire : vfx().graphModel.getWireModels()) {
            if (wire != null && getModelElement(wire.getFromPort()) != null && getModelElement(wire.getToPort()) != null) createAndAddModelElement(wire);
        }
    }

    /** @param otherwise where it goes if it has no place on this canvas yet */
    private void place(NodeModel node, boolean source, Vector2f otherwise) {
        if (getModelElement(node) != null) return;
        var at = canvases().getOrDefault(place, Map.of()).getOrDefault(node.getUid(), otherwise);
        put(new PlacedElement(this, node, source, new Vector2f(at)));
    }

    private void removeAllBut(Predicate<ModelElement> stays) {
        var model = vfx().graphModel;
        removeAllBut(CardElement.NODE_LAYER, stays);
        removeAllBut(WireElement.WIRE_LAYER, element -> element.getModel() instanceof WireModel wire
                ? model.getWireModels().contains(wire) && getModelElement(wire.getFromPort()) != null && getModelElement(wire.getToPort()) != null
                : element.getModel() instanceof WireReroutePointModel bend && model.getWireReroutePointModels().contains(bend)
                        && bend.getSourcePort() != null && getModelElement(bend.getSourcePort()) != null);
    }

    private void removeAllBut(String layer, Predicate<ModelElement> stays) {
        for (var child : List.copyOf(getLayer(layer).getChildren())) {
            if (child instanceof ModelElement element && !stays.test(element)) removeElement(element);
        }
    }

    private Map<UUID, Map<UUID, Vector2f>> canvases() {
        return ((VFXGraphModel) vfx().graphModel).getCanvases();
    }

    /** What has no place of its own stays where it is from the first change on, whatever becomes of the nodes around it. */
    private void keepPlaces() {
        if (place == null || isReadOnly()) return;
        var places = new HashMap<UUID, Vector2f>();
        for (var child : getLayer(CardElement.NODE_LAYER).getChildren()) {
            if (child instanceof PlacedElement placed) places.put(placed.getModel().getUid(), new Vector2f(placed.place()));
        }
        if (places.isEmpty()) canvases().remove(place);
        else canvases().put(place, places);
    }

    /** The nodes to work on at {@code place}: its own, and whatever was left over since it was opened. */
    private Set<AbstractNodeModel> nodesAt(AbstractNodeModel place) {
        var nodes = new LinkedHashSet<>(outline().nodesOf(place));
        outline().users().forEach((node, users) -> {
            if (!users.isEmpty() || node == place || strangers.contains(node.getUid())) return;
            nodes.add(node);
            nodes.addAll(outline().nodesOf(node));
        });
        return nodes;
    }

    /** What decides which elements there are; everything else changes inside of them. */
    private List<Object> shape() {
        var shape = new ArrayList<>();
        var model = vfx().graphModel;
        shape.add(place);
        var at = getPlace();
        if (at != null) {
            shape.add(nodesAt(at));
            shape.add(outline().sharedBy(at));
            for (var node : nodesAt(at)) shape.add(outline().sharedBy(node));
            shape.addAll(model.getWireReroutePointModels());
        } else {
            for (var emitter : outline().emitters()) {
                shape.add(emitter);
                shape.add(EmitterParents.isFollowing(emitter));
                emitter.sections().forEach(section -> shape(section, shape));
            }
            for (var section : outline().loose()) {
                shape(section, shape);
                if (VFXContext.of(section) instanceof GroupContext group) shape.add(group.inputs(outline()));
            }
            shape.add(outline().users());
            shape.addAll(model.getStickyNoteModels());
            shape.addAll(model.getPlacematModels());
        }
        for (var wire : model.getWireModels()) {
            if (wire != null) shape.add(List.of(wire, Objects.hashCode(wire.getFromPort()), Objects.hashCode(wire.getToPort())));
        }
        return shape;
    }

    private static void shape(ContextNodeModel section, List<Object> shape) {
        shape.add(section);
        shape.add(EditorParts.isOn(section));
        for (var block : section.getBlocks()) {
            shape.add(block);
            shape.add(EditorParts.isOn(block));
        }
    }

    // The elements of one model can be anywhere, or nowhere: the cards are made anew when that changes.

    @Override
    protected void deleteElementsFromChangeSet(GraphChangeset changes) {
        if (vfx() == null || place != null) super.deleteElementsFromChangeSet(changes);
    }

    @Override
    protected void addElementsFromChangeSet(GraphChangeset changes, List<GraphElement<?>> placemats) {
        if (vfx() == null) super.addElementsFromChangeSet(changes, placemats);
    }

    @Override
    protected void updateChangedModels(Map<UUID, ChangeHintList> changed, List<GraphElement<?>> placemats) {
        if (vfx() != null) {
            int before = outline == null ? 0 : outline.emitters().size() + outline.loose().size();
            outline = null;
            // there is nothing to see of a new section on the canvas of a module
            if (place != null && before > 0 && outline().emitters().size() + outline().loose().size() > before) place = null;
            var now = shape();
            if (!now.equals(shape)) {
                if (getPlace() == null || shape.isEmpty() || !place.equals(shape.getFirst())) {
                    stale = true;
                    return;
                }
                showComputation(getPlace());
                shape = now;
            }
        }
        super.updateChangedModels(changed, placemats);
        refreshRows();
    }

    @Override
    protected void updateGraphModelChanges() {
        super.updateGraphModelChanges();
        if (!stale) return;
        record();
        rebuildGraphUI();
    }

    /** After values were written right into the graph. */
    void valuesChanged() {
        refreshGraphLogger();
        refreshRows();
    }

    private void refreshRows() {
        if (vfx() == null) return;
        for (var element : getLayer(CardElement.NODE_LAYER).getChildren()) {
            if (element instanceof CardElement card) card.refresh();
            if (element instanceof SharedCard card) card.refresh();
            if (element instanceof NodeElement node && node.getNodeTittle() != null) {
                var title = ValueText.heading(node.getModel());
                var label = node.getNodeTittle().getNodeTittle();
                if (!title.equals(label.getText())) label.setText(title);
            }
        }
        inspect();
        parameters.refresh();
        path.show(pathTo(getPlace()));
    }

    @Override
    public void batchSelection(Runnable change) {
        super.batchSelection(change);
        inspect();
    }

    /** A node shows its parameters like a module does, not the looks a node can have. */
    private void inspect() {
        if (vfx() == null || getSelected().size() != 1) return;
        var model = getSelected().iterator().next();
        if (model instanceof ICustomNodeModel && model instanceof AbstractNodeModel node && getModelElement(node) != null && !parameters.shows(node)) parameters.show(node);
    }

    @Override
    public void rebuildGraphUI() {
        stale = false;
        if (vfx() == null) {
            super.rebuildGraphUI();
            return;
        }
        new Inheritance(vfx()).sync();
        new GroupEdits(vfx()).sync();
        rebuild();
        recorded = state();
    }

    private void rebuild() {
        var chosen = getSelected().stream().map(Model::getUid).toList();
        float scrolled = inspector.scrollerView.verticalScroller.getValue();
        super.rebuildGraphUI();
        batchSelection(() -> {
            for (var uid : chosen) {
                var model = model(uid);
                if (model != null && getModelElement(model) != null) addSelected(model);
            }
        });
        takeKeys();
        inspector.scrollerView.verticalScroller.setValue(scrolled);
        showTools();
    }

    /** Shows the graph from {@code place}. Nothing of it changes, and saving a large one to find that out takes long. */
    private void look(@Nullable UUID place) {
        this.place = place;
        int left = building;
        rebuild();
        touched = false;
        building = left;
    }

    /** Shows what is computed for a module, a section or several of them. */
    public void open(AbstractNodeModel node) {
        if (vfx() == null || !(node instanceof NodeModel)) return;
        if (touched) record();
        if (place == null) left = sight();
        strangers.clear();
        outline().users().forEach((other, users) -> {
            if (users.isEmpty()) strangers.add(other.getUid());
        });
        look(outline().placeOf(node).getUid());
        var at = getPlace();
        batchSelection(() -> {
            clearAllSelected();
            if (at != null) addSelected(at);
        });
        fitting = arrived = true;
        sought = null;
    }

    /** Back to the emitters. */
    public void close() {
        var from = getPlace();
        if (place == null) return;
        if (touched) record();
        arrived = false;
        look(null);
        restoreSight();
        batchSelection(() -> {
            clearAllSelected();
            if (from != null && getModelElement(from) != null) addSelected(from);
        });
    }

    /** Unfolding the variables does not cover the cards, unless they have been moved there. */
    private void makeRoom() {
        var variables = dockManager.getCornerPanel(DockSlot.TOP_LEFT);
        boolean open = variables != null && !variables.isCollapsed();
        if (open && !variablesOpen && sought == null && Arrays.equals(fitted, sight())) fitting = true;
        variablesOpen = open;
    }

    private float[] sight() {
        return new float[]{graphView.getOffsetX(), graphView.getOffsetY(), graphView.getScale()};
    }

    /** The emitters as they were seen before a module was opened. */
    private void restoreSight() {
        fitting = left == null;
        if (left == null) return;
        graphView.setScale(left[2]);
        graphView.setOffsetX(left[0]);
        graphView.setOffsetY(left[1]);
        graphView.centerOn(left[0] + graphView.getContentWidth() / left[2] / 2, left[1] + graphView.getContentHeight() / left[2] / 2);
    }

    @Override
    protected void registerModelElement(ModelElement element) {
        if (element instanceof SectionRow row && row.isStandIn()) return;
        super.registerModelElement(element);
    }

    @Override
    protected void unregisterModelElement(ModelElement element) {
        if (element instanceof SectionRow row && row.isStandIn()) return;
        super.unregisterModelElement(element);
    }

    @Override
    @Nullable
    public Vector4f contentRectOf(@Nullable Model model) {
        var element = getModelElement(model);
        if (element instanceof OverviewRow<?>) return null;
        return element instanceof PlacedElement placed ? placed.rect() : super.contentRectOf(model);
    }

    private List<FreeRoom> panels() {
        var panels = new ArrayList<>(dockManager.cornerPanels.values());
        panels.addAll(dockManager.floatingPanels);
        float x = graphView.getContentX(), y = graphView.getContentY();
        return panels.stream().filter(panel -> panel.isDisplayed() && !panel.isCollapsed()).map(panel -> new FreeRoom(panel.getPositionX() - x, panel.getPositionY() - y,
                panel.getPositionX() - x + panel.getSizeWidth(), panel.getPositionY() - y + panel.getSizeHeight())).toList();
    }

    private List<FreeRoom> freeRooms() {
        float bottom = graphView.getContentHeight() - (warned ? WARNING_BAR : 3) - (hint.isVisible() ? Math.max(13, hint.getSizeHeight()) : 0);
        return FreeRoom.around(panels(), graphView.getContentWidth(), Math.max(0, bottom));
    }

    @Override
    public void fitGraph(float minX, float minY, float maxX, float maxY, float padding) {
        float wide = maxX - minX + 2 * padding, high = maxY - minY + 2 * padding;
        ToDoubleFunction<FreeRoom> scaleIn = room -> Mth.clamp(Math.min(room.width() / wide, room.height() / high), smallest, 1.5f);
        var room = freeRooms().stream().max(Comparator.comparingDouble(scaleIn).thenComparingDouble(free -> free.width() * free.height())).orElse(null);
        if (vfx() == null || room == null) {
            super.fitGraph(minX, minY, maxX, maxY, padding);
            return;
        }
        float scale = (float) scaleIn.applyAsDouble(room);
        graphView.setScale(scale);
        float roomX = room.width() / scale, roomY = room.height() / scale;
        // the module is on the right of what is computed for it
        float x = wide <= roomX ? (minX + maxX) / 2 : place == null ? minX - padding + roomX / 2 : maxX + padding - roomX / 2;
        float y = high <= roomY ? (minY + maxY) / 2 : minY - padding + roomY / 2;
        graphView.centerOn(x + (graphView.getContentWidth() - room.left() - room.right()) / 2 / scale,
                y + (graphView.getContentHeight() - room.top() - room.bottom()) / 2 / scale);
    }

    /** A module on a card is seen with all of the card. */
    @Override
    public void fitSelection() {
        if (vfx() == null) {
            super.fitSelection();
            return;
        }
        var chosen = new LinkedHashSet<ModelElement>();
        for (var model : getSelected()) {
            var element = getModelElement(model);
            var card = element instanceof OverviewRow<?> ? element.getFirstAncestorOfType(CardElement.class) : element;
            if (card != null) chosen.add(card);
        }
        if (chosen.isEmpty()) fitGraphChildren();
        else fit(chosen, 15);
    }

    @Override
    public void reveal(Model model) {
        if (vfx() == null) {
            super.reveal(model);
            return;
        }
        if (getModelElement(model) == null && model instanceof AbstractNodeModel node) {
            var at = outline().placeOf(node);
            if (at == node || node instanceof BlockNodeModel) close();
            else open(node);
        }
        var element = getModelElement(model);
        if (element == null) return;
        batchSelection(() -> {
            clearAllSelected();
            addSelected(model);
        });
        if (element.getSizeWidth() > 0) {
            fitting = false;
            show(element);
        } else {
            bring(model);
        }
    }

    /** Moves the canvas if need be, once {@code model} is laid out. */
    void bring(Model model) {
        fitting = true;
        sought = model.getUid();
    }

    /** Moves the canvas until the panels leave all of it free, no further than that takes. What there is no room for gets smaller. */
    private void show(ModelElement element) {
        float scale = graphView.getScale(), width = graphView.getContentWidth(), height = graphView.getContentHeight();
        float left = graphView.getOffsetX(), top = graphView.getOffsetY();
        float x = (element.getPositionX() - graphView.getContentX() - left) * scale, y = (element.getPositionY() - graphView.getContentY() - top) * scale;
        float wide = element.getSizeWidth() * scale, high = element.getSizeHeight() * scale;
        var rooms = freeRooms();
        float least = Math.min(scale, legible());
        if (scale > least && rooms.stream().noneMatch(free -> wide <= free.width() && high <= free.height())) {
            smallest = least;
            fit(List.of(element), EDGE);
            smallest = 0;
            return;
        }
        var room = rooms.stream().max(Comparator.<FreeRoom>comparingDouble(free -> Math.min(free.width(), wide) * Math.min(free.height(), high))
                .thenComparingDouble(free -> -Math.abs(missing(x, wide, free.left(), free.right())) - Math.abs(missing(y, high, free.top(), free.bottom()))))
                .orElseGet(() -> new FreeRoom(0, 0, width, height));
        float byX = missing(x, wide, room.left(), room.right()), byY = missing(y, high, room.top(), room.bottom());
        if (byX != 0 || byY != 0) graphView.centerOn(left + (byX + width / 2) / scale, top + (byY + height / 2) / scale);
    }

    /** What is too long for the room shows where it starts. */
    private static float missing(float at, float length, float from, float to) {
        if (at >= from && at + length <= to) return 0;
        float room = Math.min(EDGE, Math.max(0, (to - from - length) / 2));
        return at < from || length > to - from ? at - from - room : at + length - to + room;
    }

    /** Of several emitters it says which one it is about. */
    @Override
    protected Component formatGraphLogEntry(GraphLogger.Entry entry) {
        var text = super.formatGraphLogEntry(entry);
        if (told == null || told.emitters().size() < 2 || !(entry.context() instanceof AbstractNodeModel node)) return text;
        var emitter = emitterOf(told, told.placeOf(node));
        return emitter == null ? text : Component.empty().append(EditorParts.nameOf(emitter, told.emitters().indexOf(emitter))).append(" · ").append(text);
    }

    @Override
    protected UIElement createGraphLogRow(GraphLogger.Entry entry) {
        var row = super.createGraphLogRow(entry);
        if (vfx() != null && entry.context() instanceof AbstractNodeModel node && getModelElement(node) == null) {
            row.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                reveal(node);
                event.stopPropagation();
            });
        }
        return row;
    }

    // ---- selecting ---------------------------------------------------------------------------

    void pick(ModelElement element, UIEvent event) {
        var model = element.getModel();
        if (model == null || !element.allowGraphMouseDown(event)) return;
        batchSelection(() -> {
            boolean several = event.isCtrlDown() && getSelected().stream().allMatch(other -> other.getClass() == model.getClass());
            if (several && isSelected(model)) {
                removeSelected(model);
                return;
            }
            if (!several && (event.button == 0 || !isSelected(model))) clearAllSelected();
            addSelected(model);
        });
    }

    @Override
    public void onGraphElementMouseDown(ModelElement element, UIEvent event) {
        if (vfx() != null && place != null) {
            dragOnCanvas(element, event);
            return;
        }
        if (vfx() != null && element.allowGraphMouseDown(event)) {
            // rows do not move with what is dragged
            batchSelection(() -> List.copyOf(getSelected()).stream()
                    .filter(model -> getModelElement(model) instanceof OverviewRow<?>)
                    .forEach(this::removeSelected));
        }
        super.onGraphElementMouseDown(element, event);
    }

    // ---- moving on a canvas ------------------------------------------------------------------

    /** @param chosen whether {@code target} was selected before */
    private record CanvasMove(boolean chosen, Model target, List<Model> models) {
    }

    @Nullable
    private Vector2f placeOnCanvas(Model model) {
        if (getModelElement(model) instanceof PlacedElement placed) return placed.place();
        return model instanceof IMovable movable && (!(model instanceof GraphElementModel element) || element.isMovable()) ? movable.getPosition() : null;
    }

    private void dragOnCanvas(ModelElement element, UIEvent event) {
        var model = element.getModel();
        if (model == null || !element.allowGraphMouseDown(event)) return;
        boolean chosen = isSelected(model);
        batchSelection(() -> {
            if (!event.isCtrlDown() && !chosen) clearAllSelected();
            addSelected(model);
            moveElementTop(element);
        });
        if (isReadOnly()) return;
        var models = getSelected().stream().filter(other -> placeOnCanvas(other) != null).toList();
        if (!models.isEmpty()) startDrag(new CanvasMove(chosen, model, models), Icons.MOVE).setDragTexture(-6, -6, 12, 12);
    }

    /** Null while it is still only a click. */
    @Nullable
    private Vector2f movedBy(CanvasMove move, UIEvent event) {
        float x = event.x - event.dragStartX, y = event.y - event.dragStartY;
        clearSnapGuides();
        return x * x + y * y < 1 ? null : resolveDragOffset(move.models, getContentViewContainer().getLocalMouseNormal(x, y), event.isAltDown());
    }

    @Override
    protected void onDragSourceUpdate(UIEvent event) {
        if (!(event.dragHandler.draggingObject instanceof CanvasMove move)) {
            super.onDragSourceUpdate(event);
            return;
        }
        var way = Objects.requireNonNullElseGet(movedBy(move, event), Vector2f::new);
        for (var model : move.models) {
            var element = getModelElement(model);
            if (element == null) continue;
            var at = new Vector2f(placeOnCanvas(model)).add(way);
            Style.importantPipeline(element.getLayout(), layout -> layout.left(at.x).top(at.y));
        }
    }

    @Override
    protected void onDragEnd(UIEvent event) {
        if (!(event.dragHandler.draggingObject instanceof CanvasMove move)) {
            super.onDragEnd(event);
            return;
        }
        var way = movedBy(move, event);
        clearSnapGuides();
        if (way == null) {
            batchSelection(() -> {
                if (event.isCtrlDown() && !move.chosen) return;
                if (event.isCtrlDown()) {
                    if (getSelected().size() > 1) removeSelected(move.target);
                    return;
                }
                clearAllSelected();
                addSelected(move.target);
            });
            return;
        }
        edit("graph.commands.move", () -> move.models.forEach(model -> {
            if (getModelElement(model) == null) return;
            var at = new Vector2f(placeOnCanvas(model)).add(way);
            if (getModelElement(model) instanceof PlacedElement placed) {
                placed.place(at);
                canvases().get(place).put(model.getUid(), at);
            } else {
                ((IMovable) model).setPosition(at);
            }
        }));
    }

    private <T> List<T> selected(Class<T> type) {
        return getSelected().stream().filter(type::isInstance).map(type::cast).toList();
    }

    private List<Emitter> selectedEmitters() {
        return outline().emitters().stream().filter(emitter -> isSelected(emitter.initialize())).toList();
    }

    // ---- changing ----------------------------------------------------------------------------

    void edit(String name, Runnable change) {
        edit(Component.translatable(name), change);
    }

    private void edit(Component name, Runnable change) {
        dispatchCommand(new GraphEdit(name, change));
        outline = null;
    }

    @Override
    public void apply(GraphLogger.Fix fix) {
        if (vfx() == null) super.apply(fix);
        else edit(fix.name(), fix.change());
    }

    /** One step of the history. */
    public void edit(Runnable change) {
        edit("photon.vfx.editor.values", change);
    }

    private VFXEdits edits() {
        return new VFXEdits(vfx());
    }

    @Override
    public boolean dispatchCommand(IGraphCommand command) {
        if (vfx() == null) return super.dispatchCommand(command);
        record();
        keepPlaces();
        boolean done = super.dispatchCommand(command);
        if (done && vfx() != null) {
            recorded = state();
            settle();
            touched = false;
        }
        return done;
    }

    /**
     * Has the modules that use a group follow it, and the emitters that have a parent that. It is no step of the
     * history: it comes with whatever changed the other, and again when that is undone. Not while a name is being typed:
     * half of it is another name, and what the modules gave the input would be lost.
     */
    private void settle() {
        boolean followed = new Inheritance(vfx()).sync();
        var groups = new GroupEdits(vfx());
        behind = isTyping() && !entered && groups.movesInputs();
        if (!behind) followed |= groups.sync();
        if (!followed) return;
        outline = null;
        recorded = state();
        refreshGraphLogger();
    }

    private VFXGraphModel model() {
        return (VFXGraphModel) vfx().graphModel;
    }

    @Override
    public CompoundTag toSave(CompoundTag graph) {
        return vfx() == null ? graph : VFXGraphModel.withPicture(graph, previewTool.getPicture().getPng());
    }

    /** What the history compares: looking at it from elsewhere is no change of it. */
    private CompoundTag state() {
        return VFXGraphModel.withoutPreview(model().serializeNBT(Platform.getFrozenRegistry()));
    }

    private boolean isTyping() {
        return getModularUI() != null && getModularUI().getFocusedElement() instanceof TextField;
    }

    boolean hasEntered() {
        return entered;
    }

    /** The table shows the emitter that was selected last. */
    private void follow() {
        var emitters = vfx() == null ? List.<Emitter>of() : selectedEmitters();
        var now = emitters.size() == 1 ? emitters.getFirst().initialize().getUid() : null;
        if (now != null && !now.equals(chosen)) particleTable.choose(now);
        chosen = now;
    }

    /** Values are written right into the graph while they are being changed: makes a step of the history of that. */
    private void record() {
        if (recorded == null || vfx() == null) return;
        var before = recorded;
        var after = state();
        if (!after.equals(before)) {
            recorded = after;
            historyStack.pushHistory(Component.translatable("photon.vfx.editor.values"), EditAction.of(() -> restore(after), () -> restore(before)),
                    new Values(gesture), false);
        }
        settle();
        touched = false;
    }

    /** What is dragged or typed in one go is one step. */
    private record Values(long gesture) {
    }

    private long gesture() {
        return getModularUI() == null ? 0 : getModularUI().getGesture();
    }

    boolean isHandOn() {
        return getModularUI() != null && getModularUI().getLastMouseDownButton() != -1;
    }

    private void restore(CompoundTag tag) {
        var preview = model().getPreview();
        model().deserializeNBT(Platform.getFrozenRegistry(), tag);
        model().setPreview(preview);
        rebuildGraphUI();
    }

    void setOn(AbstractNodeModel node, boolean on) {
        edit(on ? "photon.vfx.editor.switch_on" : "photon.vfx.editor.switch_off", () -> node.setState(on ? ModelState.ENABLED : ModelState.DISABLED));
    }

    void always(NodeModel module) {
        edit("photon.vfx.editor.always", () -> {
            module.setState(ModelState.ENABLED);
            edits().release(VFXBlock.dependsOn(module));
            VFXGraph.setInput(module, VFXBlock.ONLY_WHEN, true);
        });
    }

    void addModule(ContextNodeModel section, int index, float x, float y) {
        itemLibrary.showBlocksForContext(x, y, section, item -> {
            if (!(item instanceof BlockLibraryItem block)) return;
            if (item instanceof ModuleList.TrailItem) {
                addTrail(section, index);
                return;
            }
            var added = new BlockNodeModel[1];
            edit("photon.vfx.editor.add_module", () -> added[0] = block instanceof ModuleList.GroupItem used
                    ? new GroupEdits(vfx()).use(used.group, section, index) : edits().add(section, block.getBlockClass(), index));
            choose(added[0]);
        });
        itemLibrary.title.setText("photon.vfx.editor.add_module");
        ModuleList.show(itemLibrary, section, savedAt());
    }

    /** Where the graph is in the library, if it is. */
    @Nullable
    public IResourcePath savedAt() {
        if (source != null) return source;
        var editor = getFirstAncestorOfType(GraphEditorView.class);
        return editor == null || editor.getGraph() != getGraph() ? null : editor.getRootPath();
    }

    // ---- module groups -----------------------------------------------------------------------

    private void newGroup(Vector2f at) {
        var added = new ContextNodeModel[1];
        edit("photon.vfx.editor.new_group", () -> added[0] = new GroupEdits(vfx()).create("", room(at)).model());
        choose(added[0]);
    }

    private void pack(List<BlockNodeModel> modules) {
        var section = modules.getFirst().getContextNodeModel();
        var card = outline().cardOf(section);
        var at = room(new Vector2f(card.getPosition()).add(VFXArrangement.CARD_WIDTH + VFXArrangement.CARD_GAP, 0));
        var name = modules.size() == 1 ? ValueText.title(modules.getFirst()).getString() : "";
        var used = new BlockNodeModel[1];
        edit("photon.vfx.editor.pack", () -> used[0] = new GroupEdits(vfx()).pack(modules, name, at));
        rebuildGraphUI();
        enter(used[0]);
    }

    private void unpack(BlockNodeModel module) {
        var modules = new ArrayList<BlockNodeModel>();
        edit("photon.vfx.editor.unpack", () -> modules.addAll(new GroupEdits(vfx()).unpack(module)));
        choose(modules.toArray(GraphElementModel[]::new));
    }

    /** To where the modules of the group {@code module} uses are: another card, or another graph in place of this one. */
    void enter(BlockNodeModel module) {
        var group = VFXGroups.of(module);
        if (group == null) return;
        if (group.path() == null) {
            reveal(group.model());
            return;
        }
        enter(group.path(), group.model().getUid());
    }

    /** Opens a graph of the library in place of this one, at the card {@code sought}. */
    void enter(IResourcePath path, UUID sought) {
        var editor = getFirstAncestorOfType(GraphEditorView.class);
        var tag = VFXGraphResource.INSTANCE.getResourceInstance().getResource(path);
        if (editor == null || tag == null) return;
        record();
        var graph = VFXGraphResource.INSTANCE.deserializeGraphResource(tag, vfx().graphModel.getReferenceResolver());
        editor.enterExternalGraph(graph, VFXGraphResource.nameOf(path), path, VFXGraphView::new,
                (at, saved) -> GraphLibrary.save(VFXGraphResource.INSTANCE, at, saved));
        if (!(editor.getCurrentView() instanceof VFXGraphView inner)) return;
        inner.source = path;
        if (!GraphLibrary.isEditable(VFXGraphResource.INSTANCE, path)) {
            inner.setReadOnly(true);
            inner.rebuildGraphUI();
        }
        if (graph.graphModel.getModel(sought) instanceof ContextNodeModel model) inner.reveal(model);
    }

    private void bringHere(BlockNodeModel module) {
        var card = outline().cardOf(module);
        var at = room(new Vector2f(card.getPosition()).add(VFXArrangement.CARD_WIDTH + VFXArrangement.CARD_GAP, 0));
        edit("photon.vfx.editor.bring", () -> new GroupEdits(vfx()).bring(module, at));
        rebuildGraphUI();
        enter(module);
    }

    /** Moves a group of this graph into a graph of its own, for all graphs to use. */
    void publish(ContextNodeModel section, IResourceProvider<CompoundTag> provider) {
        var group = new Group(null, vfx(), section);
        // it is found again by its name
        if (group.name().isBlank()) VFXGraph.setOption(section, GroupContext.NAME, edits().freeGroupName(""));
        var path = GraphLibrary.add(provider, group.name(), VFXGraphResource.INSTANCE.serializeGraphResource(GroupEdits.alone(group)));
        if (path == null) return;
        edit("photon.vfx.editor.publish", () -> new GroupEdits(vfx()).replace(group, path));
        rebuildGraphUI();
    }

    /** Selects something the next tick will show. */
    void choose(@Nullable GraphElementModel... models) {
        rebuildGraphUI();
        batchSelection(() -> {
            clearAllSelected();
            for (var model : models) {
                if (model != null && getModelElement(model) != null) addSelected(model);
            }
        });
        // a new line may be below what is seen of a tall card
        if (place == null && models.length > 0 && models[0] != null && getModelElement(models[0]) != null) bring(models[0]);
    }

    boolean takes(ContextNodeModel section, BlockNodeModel module) {
        return VFXEdits.fits(module, section) && graphOf(module) != null;
    }

    /** That of another editor for a module dragged from there. */
    @Nullable
    private static VFXGraph graphOf(BlockNodeModel module) {
        return module.getGraphModel() instanceof CustomGraphModelImpl model && model.getGraph() instanceof VFXGraph graph ? graph : null;
    }

    void drop(BlockNodeModel module, ContextNodeModel section, int index, boolean copy) {
        if (!takes(section, module) || isReadOnly()) return;
        var from = graphOf(module);
        var moved = new ArrayList<BlockNodeModel>();
        if (copy || from != vfx()) {
            var copied = new VFXEdits(from).copyModules(List.of(module));
            edit("graph.duplicate", () -> moved.addAll(edits().pasteModules(copied, section, index)));
        } else {
            edit("photon.vfx.editor.move", () -> moved.add(edits().move(module, section, index)));
        }
        choose(moved.toArray(GraphElementModel[]::new));
    }

    TreeBuilder.Menu sectionMenu(Emitter emitter) {
        var menu = TreeBuilder.Menu.start();
        if (!emitter.isGrid()) {
            addable(menu, emitter, SpawnContext.class);
            addable(menu, emitter, EventContext.class);
        }
        if (VFXEdits.takesUpdate(emitter)) addable(menu, emitter, UpdateContext.class);
        addable(menu, emitter, SimulationStageContext.class);
        menu.crossLine();
        for (var output : List.of(QuadOutputContext.class, MeshOutputContext.class, RibbonOutputContext.class, SurfaceOutputContext.class, LightOutputContext.class, HazeOutputContext.class, SmokeOutputContext.class, LiquidOutputContext.class, FeedSmokeContext.class)) addable(menu, emitter, output);
        return menu;
    }

    private void addable(TreeBuilder.Menu menu, Emitter emitter, Class<? extends VFXContext> type) {
        menu.leaf(EditorParts.nameOf(type), () -> {
            var added = new ContextNodeModel[1];
            edit("photon.vfx.editor.add_section", () -> {
                added[0] = edits().add(emitter, type);
                OutputContext.dress(added[0]);
            });
            choose(added[0]);
        });
    }

    TreeBuilder.Menu attachMenu(ContextNodeModel loose) {
        var menu = TreeBuilder.Menu.start();
        for (var emitter : outline().emitters()) {
            if (VFXEdits.takes(emitter, loose)) menu.leaf(nameOf(emitter), () -> edit("photon.vfx.editor.attach", () -> edits().attach(emitter, loose)));
        }
        return menu;
    }

    /** Lets one choose what a new emitter at {@code at} starts as. */
    private void newEmitter(float x, float y, Supplier<Vector2f> at) {
        EmitterPicker.adding(this, at, null).open(x, y);
    }

    @Override
    protected boolean dropWireOutside(PortModel port, Vector2f worldPosition) {
        if (vfx() == null || place != null || !TriggerBlock.is(port.getNodeModel())) return super.dropWireOutside(port, worldPosition);
        var at = getContentViewContainer().worldToLocalLayoutOffset(worldPosition);
        EmitterPicker.adding(this, () -> at, (NodeModel) port.getNodeModel()).open(worldPosition.x, worldPosition.y);
        return true;
    }

    /** What {@code trigger} can set off, with a check at what it does. */
    TreeBuilder.Menu targetMenu(NodeModel trigger, float x, float y) {
        var menu = TreeBuilder.Menu.start();
        for (var target : edits().targets()) {
            boolean on = VFXEdits.setsOff(trigger, target);
            menu.leaf(on ? Icons.CHECK : com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture.EMPTY, nameOfTarget(target),
                    () -> edit("photon.vfx.editor.sets_off", () -> edits().setOff(trigger, target, !on)));
        }
        menu.crossLine();
        menu.leaf(Icons.ADD, "photon.vfx.editor.sets_off.new", () -> EmitterPicker.adding(this, this::middle, trigger).open(x, y));
        return menu;
    }

    Component nameOfTarget(ContextNodeModel target) {
        var emitter = emitterOf(target);
        if (emitter != null) return nameOf(emitter);
        return VFXContext.of(target) instanceof OutputEventContext event ? Component.empty().append(SectionRow.title(target)).append(" · " + event.name()) : SectionRow.title(target);
    }

    /** @param trigger brings its particles instead of its spawners; may be null */
    void addEmitter(Vector2f at, String name, Consumer<VFXSystemBuilder> build, @Nullable NodeModel trigger) {
        var added = new ContextNodeModel[1];
        edit("photon.vfx.editor.add_emitter", () -> added[0] = build(at, name, build, trigger));
        choose(added[0]);
    }

    @Nullable
    private ContextNodeModel build(Vector2f at, String name, Consumer<VFXSystemBuilder> build, @Nullable NodeModel trigger) {
        var before = new HashSet<>(outline().emitters().stream().map(Emitter::initialize).toList());
        var first = vfx().system().named(edits().freeName(name));
        build.accept(first);
        var added = VFXOutline.of(vfx()).emitters().stream().map(Emitter::initialize).filter(initialize -> !before.contains(initialize)).toList();
        if (added.isEmpty()) return null;
        var place = room(at);
        for (int i = 0; i < added.size(); i++) {
            var initialize = added.get(i);
            initialize.setPosition(i == 0 ? place : room(new Vector2f(place).add(i * (VFXArrangement.CARD_WIDTH + VFXArrangement.CARD_GAP), 0)));
            if (i == 0) continue;
            var own = ((InitializeContext) VFXContext.of(initialize)).name();
            VFXGraph.setOption(initialize, InitializeContext.NAME, "");
            VFXGraph.setOption(initialize, InitializeContext.NAME, edits().freeName(own));
        }
        if (trigger != null) edits().leaveTo(trigger, added.getFirst());
        return added.getFirst();
    }

    /** Has the particles of {@code section} each draw a ribbon behind them: a trigger, and the emitter it sets off. */
    private void addTrail(ContextNodeModel section, int index) {
        var card = outline().cardOf(section);
        var at = new Vector2f(card == null ? section.getPosition() : card.getPosition()).add(VFXArrangement.CARD_WIDTH + VFXArrangement.CARD_GAP, 0);
        var added = new ContextNodeModel[1];
        edit("photon.vfx.editor.leave_trail", () -> added[0] = build(at, EmitterTemplates.nameOf(EmitterTemplates.TRAIL).getString(), EmitterTemplates.all().get(EmitterTemplates.TRAIL),
                edits().add(section, TriggerBlock.class, index)));
        choose(added[0]);
    }

    void follow(Parent parent, Vector2f at, @Nullable NodeModel trigger) {
        parents.inherit(parent, room(at), trigger);
    }

    void paste(VFXEdits.Copy copy, @Nullable Vector2f at, @Nullable String name, @Nullable NodeModel trigger) {
        var pasted = new ArrayList<ContextNodeModel>();
        edit("graph.paste", () -> {
            pasted.addAll(edits().pasteEmitters(copy, at == null ? null : room(at), name));
            if (trigger != null && !pasted.isEmpty()) edits().leaveTo(trigger, pasted.getFirst());
        });
        choose(pasted.toArray(GraphElementModel[]::new));
    }

    /** The first place from {@code at} to the right where a card has room. */
    private Vector2f room(Vector2f at) {
        var place = new Vector2f(at);
        boolean moved = true;
        while (moved) {
            moved = false;
            for (var element : getLayer(CardElement.NODE_LAYER).getChildren()) {
                if (!(element instanceof CardElement card)) continue;
                var other = card.getModel().getPosition();
                if (Math.abs(other.x - place.x) < VFXArrangement.CARD_WIDTH && other.y < place.y + 120 && place.y < other.y + card.getSizeHeight()) {
                    place.x = other.x + VFXArrangement.CARD_WIDTH + VFXArrangement.CARD_GAP;
                    moved = true;
                }
            }
        }
        return place;
    }

    private Vector2f middle() {
        return new Vector2f(graphView.getOffsetX() + graphView.getContentWidth() / graphView.getScale() / 2 - VFXArrangement.CARD_WIDTH / 2,
                graphView.getOffsetY() + graphView.getContentHeight() / graphView.getScale() / 4);
    }

    public void arrange() {
        var at = getPlace();
        edit("photon.vfx.editor.arrange", () -> {
            if (at != null) VFXArrangement.apply(vfx(), at);
            else VFXArrangement.applyToCards(VFXOutline.of(vfx()), card -> getModelElement(card) instanceof CardElement element ? element.unfolded() : 0);
        });
        rebuildGraphUI();
        fitting = true;
    }

    // ---- the usual keys ----------------------------------------------------------------------

    /** What had the focus may be gone, and the keys would go to whoever else takes them. */
    private void takeKeys() {
        if (getModularUI() == null) return;
        var focused = getModularUI().getFocusedElement();
        if (focused == null || focused.getModularUI() != getModularUI()) focus();
    }

    @Override
    public void deleteSelectedElements(Predicate<GraphElementModel> filter) {
        if (vfx() == null || isReadOnly()) {
            super.deleteSelectedElements(filter);
            return;
        }
        if (place != null) {
            super.deleteSelectedElements(filter.and(model -> !(getModelElement(model) instanceof PlacedElement) && !model.getUid().equals(place)));
            return;
        }
        var chosen = selected(GraphElementModel.class).stream().filter(filter).toList();
        if (chosen.isEmpty()) return;
        edit("graph.delete", () -> edits().remove(chosen));
    }

    @Override
    public void cutSelectedElements() {
        if (vfx() == null) {
            super.cutSelectedElements();
            return;
        }
        var taken = place == null ? take() : null;
        copySelectedElements();
        if (taken == null) deleteSelectedElements();
        else deleteSelectedElements(taken.from::contains);
    }

    @Override
    public void copySelectedElements() {
        if (vfx() == null) {
            super.copySelectedElements();
            return;
        }
        var taken = place == null ? take() : null;
        if (taken != null) ClipboardManager.INSTANCE.copyDirect(taken.copy);
        else if (selectOwn()) super.copySelectedElements();
    }

    /** Leaves out what is on the canvas of a module without being a node there. False when that is all there is. */
    private boolean selectOwn() {
        var placed = getSelected().stream().filter(model -> getModelElement(model) instanceof PlacedElement).toList();
        if (placed.size() == getSelected().size()) return false;
        batchSelection(() -> placed.forEach(this::removeSelected));
        return true;
    }

    private record Taken(VFXEdits.Copy copy, List<? extends GraphElementModel> from) {
    }

    /** What a copy of the selection has. One kind of thing: they go to different places. */
    @Nullable
    private Taken take() {
        var emitters = selectedEmitters();
        if (!emitters.isEmpty()) return new Taken(edits().copy(emitters), emitters.stream().map(Emitter::initialize).toList());
        var sections = selected(ContextNodeModel.class);
        if (!sections.isEmpty()) return new Taken(edits().copySections(sections), sections);
        var modules = selected(BlockNodeModel.class);
        if (!modules.isEmpty()) return new Taken(edits().copyModules(modules), modules);
        var computations = selected(AbstractNodeModel.class);
        return computations.isEmpty() ? null : new Taken(edits().copyComputations(computations), computations);
    }

    @Nullable
    private static VFXEdits.Copy copied() {
        if (ClipboardManager.INSTANCE.getClipboardType() != VFXEdits.Copy.class) return null;
        return ClipboardManager.INSTANCE.paste() instanceof VFXEdits.Copy copy ? copy : null;
    }

    @Override
    public void pasteElements() {
        var copy = vfx() == null ? null : copied();
        if (copy == null) {
            super.pasteElements();
            return;
        }
        var ui = getModularUI();
        boolean pointed = ui != null && graphView.isSelfOrChildHover() && graphView.isMouseOverContent(ui.getLastMouseX(), ui.getLastMouseY());
        put(copy, pointed ? getContentViewContainer().worldToLocalLayoutOffset(new Vector2f(ui.getLastMouseX(), ui.getLastMouseY())) : middle());
    }

    @Override
    public void pasteElementsAt(@Nullable Vector2f at) {
        var copy = vfx() == null ? null : copied();
        if (copy == null) super.pasteElementsAt(at);
        else put(copy, at == null ? middle() : at);
    }

    @Override
    public void duplicateSelectedElements() {
        var taken = vfx() == null || place != null ? null : take();
        if (taken == null) {
            if (vfx() == null || selectOwn()) super.duplicateSelectedElements();
        } else if (taken.copy.kind() != VFXEdits.Kind.MODULES) {
            put(taken.copy, new Vector2f(selectedPosition()));
        } else if (!isReadOnly()) {
            var modules = selected(BlockNodeModel.class);
            var sections = new LinkedHashMap<ContextNodeModel, List<BlockNodeModel>>();
            for (var module : modules) sections.computeIfAbsent(module.getContextNodeModel(), section -> new ArrayList<>()).add(module);
            var added = new ArrayList<BlockNodeModel>();
            edit("graph.duplicate", () -> sections.forEach((section, own) -> {
                int last = own.stream().mapToInt(section::indexOf).max().orElse(-1);
                added.addAll(edits().pasteModules(edits().copyModules(own), section, last + 1));
            }));
            choose(added.toArray(GraphElementModel[]::new));
        }
    }

    private Vector2f selectedPosition() {
        var section = selected(ContextNodeModel.class).stream().findFirst().orElse(null);
        var emitter = section == null ? null : emitterOf(section);
        return emitter != null ? emitter.initialize().getPosition() : section != null ? section.getPosition() : middle();
    }

    private void put(VFXEdits.Copy copy, Vector2f at) {
        if (isReadOnly() || place != null) return;
        switch (copy.kind()) {
            case EMITTERS -> paste(copy, at, null, null);
            case SECTIONS -> {
                // into the emitter that is selected, or that something is selected in
                var into = selected(AbstractNodeModel.class).stream().map(this::emitterOf).filter(Objects::nonNull).findFirst().orElse(null);
                var pasted = new ArrayList<GraphElementModel>();
                edit("graph.paste", () -> pasted.addAll(edits().pasteSections(copy, into == null ? null : into.initialize(), room(at))));
                choose(pasted.toArray(GraphElementModel[]::new));
            }
            case MODULES -> putModules(copy);
            case COMPUTATIONS -> {
                var pasted = new ArrayList<GraphElementModel>();
                edit("graph.paste", () -> pasted.addAll(edits().pasteComputations(copy)));
                choose(pasted.toArray(GraphElementModel[]::new));
            }
        }
    }

    private void putModules(VFXEdits.Copy copy) {
        // behind the module that is selected, or at the end of the section that is
        var modules = selected(BlockNodeModel.class);
        var section = !modules.isEmpty() ? modules.getLast().getContextNodeModel() : selected(ContextNodeModel.class).stream().findFirst().orElse(null);
        if (section == null) {
            say(Component.translatable("photon.vfx.editor.paste_where"));
            return;
        }
        int index = modules.isEmpty() ? -1 : section.indexOf(modules.getLast()) + 1;
        var emitter = emitterOf(section);
        var pasted = new ArrayList<BlockNodeModel>();
        var left = new ArrayList<Component>();
        edit("graph.paste", () -> {
            if (emitter == null) {
                pasted.addAll(edits().pasteModules(copy, section, index));
                return;
            }
            var done = edits().pasteModules(copy, emitter, section, index);
            pasted.addAll(done.modules());
            left.addAll(done.left());
        });
        choose(pasted.toArray(GraphElementModel[]::new));
        if (!left.isEmpty()) say(Component.translatable("photon.vfx.editor.paste_left", ComponentUtils.formatList(left, Component.literal(", "))));
    }

    /** For a moment, in nobody's way. */
    private void say(Component text) {
        Dialog.showNotification(text.getString(), 4).show(this);
    }

    // ---- menus -------------------------------------------------------------------------------

    @Override
    protected TreeBuilder.Menu createMenu(float x, float y) {
        if (isReadOnly() || getGraph() == null) return super.createMenu(x, y);
        if (vfx() == null) {
            var menu = super.createMenu(x, y);
            menu.crossLine();
            FunctionMenu.addTo(menu, this, selected(GraphElementModel.class), getContentViewContainer().worldToLocalLayoutOffset(new Vector2f(x, y)));
            return menu;
        }
        var at = getContentViewContainer().worldToLocalLayoutOffset(new Vector2f(x, y));
        if (place != null) {
            var menu = super.createMenu(x, y).remove("graph.auto_layout").remove(ContextualMenuHelpers.CREATE_STICKY_NOTE_ITEM.getName())
                    .remove(ContextualMenuHelpers.CREATE_PLACEMAT_ITEM.getName())
                    .remove("graph.commands.covert_wires_to_portals");
            menu.crossLine();
            FunctionMenu.addTo(menu, this, selected(GraphElementModel.class), at);
            return menu.leaf("photon.vfx.editor.arrange", this::arrange).leaf("photon.vfx.editor.back", this::close);
        }
        var menu = TreeBuilder.Menu.start();
        var modules = selected(BlockNodeModel.class);
        var emitters = selectedEmitters();
        var section = selected(ContextNodeModel.class).stream().filter(model -> emitterOf(model) != null || isGroup(model)).findFirst().orElse(null);
        if (!modules.isEmpty()) {
            if (modules.size() == 1) moduleMenu(menu, modules.getFirst(), x, y);
            if (modules.stream().map(BlockNodeModel::getContextNodeModel).distinct().count() == 1) menu.leaf("photon.vfx.editor.pack", () -> pack(modules));
        } else if (!emitters.isEmpty()) {
            var emitter = emitters.getFirst();
            if (emitters.size() == 1) {
                menu.branch("photon.vfx.editor.add_section", branch -> {
                    for (var child : sectionMenu(emitter).build().getChildren()) {
                        if (child.getContent() == null) branch.crossLine();
                        else branch.leaf(child.getKey().getB(), child.getContent());
                    }
                });
                boolean only = emitter.initialize().getUid().equals(alone);
                menu.leaf(only ? Icons.CHECK : com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture.EMPTY, "photon.vfx.editor.alone", () -> playAlone(only ? null : emitter));
                if (EmitterParents.isFollowing(emitter)) menu.branch("photon.vfx.inherit", branch -> parents.addTo(branch, emitter));
                parents.addPublish(menu, emitter);
            }
        } else if (section != null) {
            menu.leaf("photon.vfx.editor.add_module", () -> addModule(section, -1, x, y));
            if (isGroup(section)) menu.branch("photon.vfx.editor.publish", branch -> {
                for (var provider : VFXGraphResource.INSTANCE.getResourceInstance().listWritableProviders()) {
                    branch.leaf(provider.getType().getIcon(), provider.getDisplayName(), () -> publish(section, provider));
                }
            });
            else menu.leaf("photon.vfx.editor.open", () -> open(section));
            revertable(menu, section);
            var emitter = emitterOf(section);
            if (emitter != null && VFXEdits.canMove(emitter, section, -1)) menu.leaf("photon.vfx.editor.move_up", () -> edit("photon.vfx.editor.move", () -> edits().move(emitter, section, -1)));
            if (emitter != null && VFXEdits.canMove(emitter, section, 1)) menu.leaf("photon.vfx.editor.move_down", () -> edit("photon.vfx.editor.move", () -> edits().move(emitter, section, 1)));
        }
        if (!getSelected().isEmpty()) {
            menu.crossLine();
            if (!selected(AbstractNodeModel.class).isEmpty()) {
                menu.leaf("graph.cut", this::cutSelectedElements).leaf("graph.copy", this::copySelectedElements).leaf("graph.duplicate", this::duplicateSelectedElements);
            }
            menu.leaf("graph.delete", () -> deleteSelectedElements());
        }
        var copy = copied();
        if (copy != null && (copy.kind() != VFXEdits.Kind.MODULES || !modules.isEmpty() || section != null || !emitters.isEmpty())) menu.leaf("graph.paste", () -> put(copy, at));
        menu.crossLine();
        menu.leaf("photon.vfx.editor.add_emitter", () -> newEmitter(x, y, () -> at));
        menu.leaf("photon.vfx.editor.new_group", () -> newGroup(at));
        menu.leaf(ContextualMenuHelpers.CREATE_STICKY_NOTE_ITEM.getName(), () -> dispatchCommand(new GraphCommands.CreateStickyNoteCommand(at)));
        menu.leaf(ContextualMenuHelpers.CREATE_PLACEMAT_ITEM.getName(),
                () -> dispatchCommand(new GraphCommands.CreatePlacematCommand("Placemat", at, new Vector2f(200, 150))));
        menu.crossLine();
        menu.leaf("photon.vfx.editor.arrange", this::arrange);
        appendPanelMenu(menu);
        return menu;
    }

    private void revertable(TreeBuilder.Menu menu, NodeModel part) {
        if (parents.isChanged(part, null)) menu.leaf(Icons.REPLAY, "photon.vfx.inherit.revert", () -> parents.revert(part, null));
    }

    private void moduleMenu(TreeBuilder.Menu menu, BlockNodeModel module, float x, float y) {
        menu.leaf("photon.vfx.editor.open", () -> open(module));
        if (VFXBlock.dependsOn(module) != null) menu.branch("photon.vfx.editor.when", branch -> EditorParts.addWhen(branch, this, module, x, y));
        revertable(menu, module);
        var group = VFXGroups.of(module);
        if (group == null) return;
        menu.leaf("photon.vfx.editor.enter", () -> enter(module));
        menu.leaf("photon.vfx.editor.unpack", () -> unpack(module));
        if (group.path() != null) menu.leaf("photon.vfx.editor.bring", () -> bringHere(module));
    }

    public boolean isUnfolded(AbstractNodeModel node) {
        return unfolded.contains(node.getUid());
    }

    public void setUnfolded(AbstractNodeModel node, boolean open) {
        if (open) unfolded.add(node.getUid());
        else unfolded.remove(node.getUid());
    }

    /** From the emitter down to {@code place}: what to call each, and what it leads back to. */
    private List<CanvasPath.Stop> pathTo(@Nullable AbstractNodeModel place) {
        var path = new ArrayList<CanvasPath.Stop>();
        if (place == null) return path;
        var emitter = emitterOf(place);
        var group = groupOf(place);
        if (emitter != null) path.add(new CanvasPath.Stop(nameOf(emitter), emitter.initialize()));
        if (group != null) path.add(new CanvasPath.Stop(Component.literal(group.name()), group.model()));
        else if (place instanceof BlockNodeModel block && block.getContextNodeModel() != null) {
            path.add(new CanvasPath.Stop(SectionRow.title(block.getContextNodeModel()), block.getContextNodeModel()));
        }
        path.add(new CanvasPath.Stop(place instanceof ContextNodeModel section ? SectionRow.title(section) : ValueText.title(place), null));
        return path;
    }

    private void showTools() {
        path.show(vfx() == null ? List.of() : pathTo(getPlace()));
        tools.clearAllChildren();
        var at = vfx() == null ? null : getPlace();
        hint.setText(vfx() == null ? Component.empty() : Component.translatable(isReadOnly() ? "photon.vfx.editor.hint.library"
                : at == null ? "photon.vfx.editor.hint.emitters" : "photon.vfx.editor.hint.nodes"));
        if (vfx() == null) return;
        if (at != null) {
            var back = new Button();
            back.addClass("__vfx-editor_back__");
            back.noText().setOnClick(event -> close());
            back.addChild(EditorParts.glyph(Icons.LEFT_ARROW_NO_BAR_S_WHITE, 7));
            Style.defaultPipeline(back.getLayout(), layout -> layout.width(14).heightPercent(100));
            Style.defaultPipeline(back.getStyle(), style -> style.tooltips("photon.vfx.editor.back"));
            tools.addChild(back);
        }
        if (isReadOnly()) {
            if (!VFXGraphResource.INSTANCE.getResourceInstance().listWritableProviders().isEmpty()) tools.addChild(tool("photon.vfx.editor.copy", this::copy));
            return;
        }
        if (at == null) {
            tools.addChild(tool("photon.vfx.editor.add_emitter", event -> newEmitter(event.x, event.y, this::middle)));
        }
        tools.addChild(tool("photon.vfx.editor.arrange", event -> arrange()));
    }

    /** Opens a copy that can be changed of what cannot. */
    private void copy(UIEvent event) {
        var places = VFXGraphResource.INSTANCE.getResourceInstance().listWritableProviders();
        if (places.size() == 1) {
            copyTo(places.getFirst());
            return;
        }
        var menu = TreeBuilder.Menu.start();
        for (var place : places) menu.leaf(place.getType().getIcon(), place.getDisplayName(), () -> copyTo(place));
        EditorParts.open(this, menu, event.x, event.y);
    }

    private void copyTo(IResourceProvider<CompoundTag> place) {
        var from = savedAt();
        var tag = from == null ? null : VFXGraphResource.INSTANCE.getResourceInstance().getResource(from);
        var editor = getFirstAncestorOfType(Editor.class);
        var path = tag == null ? null : GraphLibrary.add(place, VFXGraphResource.nameOf(from).getString(), tag.copy());
        if (path != null && editor != null) GraphLibrary.open(VFXGraphResource.INSTANCE, path, editor);
    }

    private static Button tool(String text, Consumer<UIEvent> click) {
        var button = new Button();
        button.setText(text).setOnClick(click::accept);
        button.textStyle(style -> style.adaptiveWidth(true));
        return button;
    }

    // ---- playing -----------------------------------------------------------------------------

    /** Plays only {@code emitter} beside the canvas, or all of them for null. */
    void playAlone(@Nullable Emitter emitter) {
        alone = emitter == null ? null : emitter.initialize().getUid();
        building = 0;
    }

    /** Also where nothing of the graph itself is another: a shader function can be. */
    private void playAnew() {
        if (vfx() == null) return;
        outline = null;
        played = null;
        // what it has from other graphs may have changed
        touched = true;
        building = Math.max(building, 0);
    }

    /** The graph as it plays: whoever sets off the one that plays alone is there too, unseen. */
    private VFXGraph played() {
        if (alone == null || !(model(alone) instanceof ContextNodeModel)) return vfx();
        var copy = new VFXGraph(false);
        copy.graphModel.setReferenceResolver(vfx().graphModel.getReferenceResolver());
        copy.graphModel.deserializeNBT(Platform.getFrozenRegistry(), vfx().graphModel.serializeNBT(Platform.getFrozenRegistry()));
        VFXEdits.playOnly(copy, alone);
        return copy;
    }

    /** Nothing has a size, or is where it belongs, before the first frame it is on. */
    private boolean isLaidOut() {
        var graph = getGraph();
        return graph != null && graph.graphModel.getNodeModels().stream().map(this::getModelElement)
                .anyMatch(element -> element != null && element.getSizeWidth() > 0);
    }

    @Override
    public void screenTick() {
        super.screenTick();
        loadedApart = null;
        // after a long frame there are several ticks in the next
        boolean laterFrame = lastWork != (lastWork = VFXScheduler.frames());
        if (opening && laterFrame) {
            opening = false;
            recorded = state();
            refreshGraphLogger();
            touched = false;
            building = 1;
        }
        path.tick();
        for (var element : getLayer(CardElement.NODE_LAYER).getChildren()) {
            if (element instanceof CardElement card) card.count();
        }
        VFXLibrary.readAhead();
        parameters.catchUp();
        if (entered && (behind || touched) || behind && !isTyping() || touched && (gesture != gesture() || !isTyping() && !isHandOn())) record();
        entered = false;
        if (fitting && isLaidOut()) {
            fitting = false;
            takeKeys();
            var element = sought == null ? null : getModelElement(model(sought));
            sought = null;
            if (element == null || arrived) {
                // what is too large to be read as a whole shows where it starts
                smallest = legible();
                fitGraphChildren();
                smallest = 0;
                fitted = element == null ? sight() : null;
            }
            arrived = false;
            if (element != null) show(element);
        }
        makeRoom();
        if (vfx() != null && !isReadOnly()) model().setPreview(previewTool.save());
        layHint();
        previewTool.showHandles(handles());
        beginning.setDisplay(vfx() != null && !isReadOnly() && getPlace() == null && outline().emitters().isEmpty());
        follow();
        if (previewTool.getStage().takeChanged()) {
            valuesChanged();
        }
        play();
        var graph = vfx();
        if (building > 0 && graph != null) tune();
        if (building < 0 || building > 0 && building-- > 0 || graph == null || !laterFrame) return;
        building = -1;
        if (touched) record();
        untilTuned = 0;
        var next = played();
        var tag = tagOf(next);
        if (tag.equals(played)) {
            if (tuned) previewTool.showTuned();
            tuned = false;
            return;
        }
        played = tag;
        building = -1;
        var compiled = VFXCompiler.compile(next, Set.of(), true);
        if (underWay == null && previewTool.tune(compiled)) {
            previewTool.showTuned();
            return;
        }
        tuned = false;
        underWay = VFXPrograms.build(next, compiled);
        if (previewTool.getShown() != null) underWay.program().prepareLike(previewTool.getShown().program());
        play();
    }

    private float legible() {
        return Math.min(1, (place == null ? LEGIBLE : LEGIBLE_IN_CANVAS) / (float) (8 * Minecraft.getInstance().getWindow().getGuiScale()));
    }

    /** Beside the panels at the bottom. */
    private void layHint() {
        float from = 4, to = graphView.getContentWidth() - 4, bottom = graphView.getContentHeight();
        for (var panel : panels()) {
            if (panel.bottom() < bottom - 24) continue;
            if (panel.left() <= from) from = Math.max(from, panel.right() + 4);
            else to = Math.min(to, panel.left() - 4);
        }
        float left = from, room = to - from;
        float wide = Math.min(room, OverviewRow.width(hint, hint.getText()) * 1.1f + 10);
        hint.setVisible(room > 60);
        Style.defaultPipeline(hint.getLayout(), layout -> layout.left(left).width(Math.max(0, wide)));
    }

    /** Of what is selected. */
    private Handles handles() {
        if (vfx() == null || isReadOnly() || getSelected().size() != 1 || !(getSelected().iterator().next() instanceof NodeModel node)) return Handles.NONE;
        var emitter = emitterOf(node);
        return Handles.of(node, emitter == null ? null : emitter.initialize());
    }

    private CompoundTag tagOf(VFXGraph graph) {
        return VFXGraphModel.withoutPlaces(graph == vfx() && recorded != null && !touched ? recorded : graph.graphModel.serializeNBT(Platform.getFrozenRegistry()));
    }

    /** Has what plays follow a number while it is being dragged. Anything else waits until nothing changes any more. */
    private void tune() {
        if (underWay != null || untilTuned < 0 || untilTuned-- > 0 || previewTool.getShown() == null) return;
        long began = System.nanoTime();
        var next = played();
        var tag = tagOf(next);
        if (!tag.equals(played)) {
            if (previewTool.tune(VFXCompiler.compile(next, Set.of(), true))) {
                played = tag;
                tuned = true;
            } else {
                untilTuned = -1;
                return;
            }
        }
        // no more than a fifth of the time
        untilTuned = (int) ((System.nanoTime() - began) / 10_000_000);
    }

    /** What is there plays on until the new one is built. */
    private void play() {
        if (underWay == null) return;
        boolean ready = underWay.program().isReady();
        previewTool.setBuilding(!ready);
        var graph = vfx();
        if (!ready || graph == null) return;
        var entry = underWay;
        underWay = null;
        // a node's mistake is on the canvas already; what the driver has to say only comes out here
        boolean works = entry.program().problems().isEmpty();
        if (graph.setBuildProblems(works || !entry.program().compiled().errors().isEmpty() ? List.of() : entry.program().problems())) refreshGraphLogger();
        building = -1;
        if (!works) return;
        previewTool.show(entry, config());
        refreshRows();
    }

    /** What {@code event} can bring its particles, in what was built last. */
    List<VFXAttribute> parametersOf(AbstractNodeModel event) {
        var shown = previewTool.getShown();
        if (shown == null) return List.of();
        var compiled = shown.program().compiled();
        return compiled.inputEvents().stream().filter(input -> input.stage().equals(event.getUid())).flatMap(input -> compiled.parameters(input).stream()).distinct().toList();
    }

    /** That of the object playing the saved graph in the open project, for its materials and values. */
    private VFXConfig config() {
        var editor = getFirstAncestorOfType(FXEditor.class);
        var view = getFirstAncestorOfType(GraphEditorView.class);
        if (editor != null && editor.runtime != null && view != null && view.getRootPath() != null) {
            for (var object : editor.runtime.objects.values()) {
                if (object instanceof VFXEmitter emitter && view.getRootPath().equals(emitter.getConfig().getGraph())) {
                    return emitter.getConfig();
                }
            }
        }
        return new VFXConfig();
    }
}
