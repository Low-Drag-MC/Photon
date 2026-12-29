package com.lowdragmc.photon.client.gameobject.emitter.data.number.curve;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.BindableUIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.CurveCanvas;
import com.lowdragmc.lowdraglib2.gui.ui.elements.CurveTools;
import lombok.Setter;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * Shared implementation of the bezier curve editors ({@link CurveGraph} / {@link RandomCurveGraph}) on LDLib2's
 * {@link CurveCanvas}, with what the wrap modes make of the span past the end keys.
 */
public abstract class AbstractCurveGraph<T> extends BindableUIElement<T> {
    /** The canvas; its background comes from the stylesheet ({@code __photon-curve-graph_canvas__}). */
    public final UIElement graphView;
    public final CurveCanvas canvas;
    /** To be put above the graph, by {@link #withTools} or by whoever has a better place for them. */
    public final CurveTools tools;
    /** The edited curve's wrap modes, which shape what is drawn before the first key and after the last. */
    @Setter
    protected Supplier<CurveWrap> preWrap = () -> CurveWrap.Clamp, postWrap = () -> CurveWrap.Clamp;

    protected AbstractCurveGraph() {
        canvas = new CurveCanvas(() -> allCurves().stream().map(ECBCurves::getSegments).toList());
        canvas.setSampler((series, x) -> sampleY(allCurves().get(series), x));
        canvas.setUnderlay(this::drawArea);
        canvas.setOnChanged(this::notifyListeners);
        canvas.addClass("__photon-curve-graph_canvas__");
        canvas.layout(layout -> {
            layout.widthPercent(100);
            layout.flex(1);
        });
        graphView = canvas;
        tools = new CurveTools(canvas);
        addChild(canvas);
    }

    /** Puts the tools above the graph. */
    public AbstractCurveGraph<T> withTools() {
        getLayout().gapAll(3);
        addChildAt(tools, 0);
        return this;
    }

    /** What 0 and 1 stand for upwards. */
    public void setRange(CurveCanvas.Range range) {
        canvas.setRange(range);
    }

    /** Formats the coordinate readout; input is the curve-space (x, y) where both spans are [0, 1]. */
    public void setCoordFormatter(BiFunction<Float, Float, String> formatter) {
        canvas.setReadout(formatter);
    }

    /** The edited curves, one per series. Subclasses call {@link #refreshGraph()} after replacing them. */
    protected abstract List<ECBCurves> allCurves();

    protected float sampleY(ECBCurves curves, float x) {
        return curves.getCurveY(x, preWrap.get(), postWrap.get());
    }

    /** Extra background drawn between the grid and the curve lines (the random graph fills the A-B area). */
    protected void drawArea(GuiGraphics graphics) {
    }

    public void refreshGraph() {
        canvas.refresh();
    }

    public void setSelected(int series, int index) {
        canvas.select(series, index);
    }
}
