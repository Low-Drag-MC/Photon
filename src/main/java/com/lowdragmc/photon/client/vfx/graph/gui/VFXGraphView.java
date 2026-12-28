package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.kilagraph.graph.util.KGGraphView;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.DockSlot;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphPanel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphView;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXConfig;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.gui.editor.FXEditor;
import dev.vfyjxf.taffy.style.TaffyDisplay;
import java.util.List;
import lombok.Getter;
import org.jetbrains.annotations.Nullable;

/** The editor of a VFX graph. What is on the canvas plays beside it without being saved. */
public class VFXGraphView extends KGGraphView {
    /** Ticks without a change before the graph is built again: dragging a number changes it every frame. */
    private static final int SETTLED = 5;

    @Getter
    private final VFXPreviewTool previewTool = new VFXPreviewTool();
    private final GraphPanel previewPanel;
    /** Ticks until the graph is built; below zero when there is nothing new. */
    private int building = -1;

    public VFXGraphView() {
        previewPanel = new GraphPanel(this, previewTool);
        getPanelLayer().addChild(previewPanel);
        dockManager.register(previewPanel, DockSlot.BOTTOM_RIGHT);
        var corner = dockManager.getCornerPanel(DockSlot.BOTTOM_RIGHT);
        if (corner != null) corner.selectTool(previewTool);
    }

    @Override
    public GraphView loadGraph(@Nullable Graph graph) {
        super.loadGraph(graph);
        // a shader function opened from here has nothing to play
        boolean plays = graph instanceof VFXGraph;
        Style.importantPipeline(previewPanel.getLayout(), layout -> layout.display(plays ? TaffyDisplay.FLEX : TaffyDisplay.NONE));
        building = plays ? 0 : -1;
        return this;
    }

    @Override
    public void refreshGraphLogger() {
        super.refreshGraphLogger();
        if (getGraph() instanceof VFXGraph) building = SETTLED;
    }

    @Override
    public void screenTick() {
        super.screenTick();
        if (building < 0 || building-- > 0 || !(getGraph() instanceof VFXGraph graph)) return;
        var entry = VFXPrograms.build(graph);
        // a node's mistake is on the canvas already; what the driver has to say only comes out here
        boolean works = entry.program().problems().isEmpty();
        graph.setBuildProblems(works || !entry.program().compiled().errors().isEmpty() ? List.of() : entry.program().problems());
        super.refreshGraphLogger();
        if (works) previewTool.show(entry, config());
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
