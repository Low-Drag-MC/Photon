package com.lowdragmc.photon.client.gameobject.emitter.data.number.curve;

import com.lowdragmc.lowdraglib2.gui.ColorPattern;
import com.lowdragmc.lowdraglib2.gui.texture.TransformTexture;
import com.lowdragmc.lowdraglib2.gui.util.DrawerHelper;
import it.unimi.dsi.fastutil.floats.Float2FloatFunction;
import lombok.Setter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Vector2f;

import java.util.ArrayList;

/**
 * @author KilaBash
 * @date 2023/5/30
 * @implNote CurveTexture
 */
public class CurveTexture extends TransformTexture {
    private final Float2FloatFunction sampler;

    private int color = ColorPattern.T_RED.color;

    @Setter
    private float width = 0.5f;

    public CurveTexture(ECBCurves curves) {
        this(curves::getCurveY);
    }

    /** Draws {@code sampler}, a normalized y for every x in 0..1. */
    public CurveTexture(Float2FloatFunction sampler) {
        this.sampler = sampler;
    }

    @Override
    public CurveTexture setColor(int color) {
        this.color = color;
        return this;
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    protected void drawInternal(GuiGraphics graphics, float mouseX, float mouseY, float x, float y, float width, float height, float partialTicks) {
        var points = new ArrayList<Vector2f>();
        for (int i = 0; i < width; i++) {
            float coordX = i * 1f / width;
            points.add(new Vector2f(coordX, sampler.get(coordX)));
        }
        if (points.size() < 2) return;
        points.add(new Vector2f(1, sampler.get(1)));
        DrawerHelper.drawLines(
                graphics,
                points.stream().map(coord -> new Vector2f(x + width * coord.x, y + height * (1 - coord.y))).toList(),
                color,
                color,
                this.width);
    }
}
