package com.lowdragmc.photon.client.gameobject.emitter.data.number.curve;

import com.lowdragmc.lowdraglib2.client.shader.LDLibRenderTypes;
import com.mojang.blaze3d.systems.RenderSystem;
import lombok.Getter;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import oshi.util.tuples.Pair;

import java.util.List;
import java.util.function.Consumer;

/** Editor for a min/max pair of {@link ECBCurves} (series 0 = A, series 1 = B) with the area between them
 *  filled; see {@link AbstractCurveGraph} for the interaction model. */
public class RandomCurveGraph extends AbstractCurveGraph<Pair<ECBCurves, ECBCurves>> {
    @Getter
    protected Pair<ECBCurves, ECBCurves> value = new Pair<>(new ECBCurves(), new ECBCurves());

    public RandomCurveGraph() {
        refreshGraph();
    }

    @Override
    protected List<ECBCurves> allCurves() {
        return List.of(value.getA(), value.getB());
    }

    public RandomCurveGraph setOnCurveChangeListener(Consumer<Pair<ECBCurves, ECBCurves>> listener) {
        registerValueListener(listener);
        return this;
    }

    @Override
    public RandomCurveGraph setValue(@Nullable Pair<ECBCurves, ECBCurves> value, boolean notify) {
        if (value == null || value.getA() == null || value.getB() == null) return this;
        this.value = value;
        if (notify) {
            notifyListeners();
        }
        // always rebuild: the caller may have mutated the same instances in place (resource load / drop)
        refreshGraph();
        return this;
    }

    @Override
    protected void drawArea(GuiGraphics graphics) {
        if (value.getA().getSegments().isEmpty() || value.getB().getSegments().isEmpty()) return;
        var buffer = graphics.bufferSource().getBuffer(LDLibRenderTypes.guiOverlay());
        RenderSystem.disableDepthTest();
        var matrix = graphics.pose().last().pose();
        int count = Math.max(1, (int) (canvas.getSizeWidth() * 2)), color = 0x40ffffff;
        var corners = new Vector2f[4];
        for (int i = 0; i < count; i++) {
            float x0 = i * 1f / count, x1 = (i + 1) * 1f / count;
            corners[0] = canvas.toScreen(x0, sampleY(value.getA(), x0));
            corners[1] = canvas.toScreen(x1, sampleY(value.getA(), x1));
            corners[2] = canvas.toScreen(x1, sampleY(value.getB(), x1));
            corners[3] = canvas.toScreen(x0, sampleY(value.getB(), x0));
            // both windings, for where the curves cross
            for (int k = 0; k < 4; k++) buffer.addVertex(matrix, corners[k].x, corners[k].y, 0).setColor(color);
            for (int k = 3; k >= 0; k--) buffer.addVertex(matrix, corners[k].x, corners[k].y, 0).setColor(color);
        }
    }
}
