package com.lowdragmc.photon.client.gameobject.emitter.data.number.color;

import com.lowdragmc.lowdraglib2.client.shader.LDLibRenderTypes;
import com.lowdragmc.lowdraglib2.gui.texture.TransformTexture;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

public class GradientColorTexture extends TransformTexture {

    public final GradientColor gradientColor;
    public final GradientMode mode;

    public GradientColorTexture(GradientColor gradientColor) {
        this(gradientColor, GradientMode.Blend);
    }

    public GradientColorTexture(GradientColor gradientColor, GradientMode mode) {
        this.gradientColor = gradientColor;
        this.mode = GradientMode.orBlend(mode);
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    protected void drawInternal(GuiGraphics graphics, float mouseX, float mouseY, float x, float y, float width, float height, float partialTicks) {
        // render color bar
        var buffer = graphics.bufferSource().getBuffer(LDLibRenderTypes.guiOverlay());
        RenderSystem.disableDepthTest();

        drawGradient(graphics.pose().last().pose(), buffer, x, y, width, height, gradientColor, mode);
    }

    @OnlyIn(Dist.CLIENT)
    public static void drawGradient(Matrix4f mat, VertexConsumer buf,
                                    float x, float y, float width, float height, GradientColor gc) {
        drawGradient(mat, buf, x, y, width, height, gc, GradientMode.Blend);
    }

    /** Draws {@code gc} as evaluated by {@code mode}: flat steps for Fixed, subdivided spans for PerceptualBlend. */
    @OnlyIn(Dist.CLIENT)
    public static void drawGradient(Matrix4f mat, VertexConsumer buf,
                                    float x, float y, float width, float height, GradientColor gc, GradientMode mode) {
        final List<Float> keys = new ArrayList<>();
        keys.add(0f);
        keys.add(1f);
        gc.getAP().forEach(v -> keys.add(v.x));
        gc.getRgbP().forEach(v -> keys.add(v.x));
        var sortedKeys = keys.stream().distinct().sorted().toList();

        final float y2 = y + height;
        final int steps = mode == GradientMode.PerceptualBlend ? PERCEPTUAL_STEPS : 1;
        for (int i = 0; i < sortedKeys.size() - 1; i++) {
            float k0 = sortedKeys.get(i);
            float k1 = sortedKeys.get(i + 1);
            if (mode == GradientMode.Fixed) {
                int c = mode.getColor(gc, (k0 + k1) / 2);
                quad(mat, buf, x + k0 * width, x + k1 * width, y, y2, c, c);
                continue;
            }
            for (int s = 0; s < steps; s++) {
                float t0 = k0 + (k1 - k0) * s / steps;
                float t1 = s == steps - 1 ? k1 : k0 + (k1 - k0) * (s + 1) / steps;
                quad(mat, buf, x + t0 * width, x + t1 * width, y, y2, mode.getColor(gc, t0), mode.getColor(gc, t1));
            }
        }
    }

    private static final int PERCEPTUAL_STEPS = 12;

    @OnlyIn(Dist.CLIENT)
    private static void quad(Matrix4f mat, VertexConsumer buf, float x0, float x1, float y, float y2, int c0, int c1) {
        float a0 = ((c0 >> 24) & 0xFF) / 255f;
        float r0 = ((c0 >> 16) & 0xFF) / 255f;
        float g0 = ((c0 >>  8) & 0xFF) / 255f;
        float b0 = ( c0        & 0xFF) / 255f;

        float a1 = ((c1 >> 24) & 0xFF) / 255f;
        float r1 = ((c1 >> 16) & 0xFF) / 255f;
        float g1 = ((c1 >>  8) & 0xFF) / 255f;
        float b1 = ( c1        & 0xFF) / 255f;

        buf.addVertex(mat, x1, y , 0).setColor(r1, g1, b1, a1);
        buf.addVertex(mat, x0, y , 0).setColor(r0, g0, b0, a0);
        buf.addVertex(mat, x0, y2, 0).setColor(r0, g0, b0, a0);
        buf.addVertex(mat, x1, y2, 0).setColor(r1, g1, b1, a1);
    }
}
