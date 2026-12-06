package com.lowdragmc.photon.client.gameobject.emitter.data.number.color;

import com.lowdragmc.lowdraglib2.gui.texture.TransformTexture;
import com.lowdragmc.lowdraglib2.gui.texture.rendering.RegisteredGuiTextureRenderer;
import com.lowdragmc.lowdraglib2.gui.texture.rendering.TransformTextureRenderer;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import net.minecraft.client.renderer.RenderPipelines;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;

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

    void drawInternal(GUIContext graphics, float x, float y, float width, float height) {
        drawGradient(graphics, x, y, width, height, gradientColor, mode);
    }

    public static void drawGradient(GUIContext graphics,
                                    float x, float y, float width, float height, GradientColor gc) {
        drawGradient(graphics, x, y, width, height, gc, GradientMode.Blend);
    }

    /** Draws {@code gc} as {@code mode} evaluates it: flat steps for Fixed, subdivided spans for PerceptualBlend. */
    public static void drawGradient(GUIContext graphics,
                                    float x, float y, float width, float height, GradientColor gc, GradientMode mode) {
        final List<Float> keys = new ArrayList<>();
        keys.add(0f);
        keys.add(1f);
        gc.getAP().forEach(v -> keys.add(v.x()));
        gc.getRgbP().forEach(v -> keys.add(v.x()));
        var sortedKeys = keys.stream().distinct().sorted().toList();

        final float y2 = y + height;
        final int steps = mode == GradientMode.PerceptualBlend ? PERCEPTUAL_STEPS : 1;
        for (int i = 0; i < sortedKeys.size() - 1; i++) {
            float k0 = sortedKeys.get(i);
            float k1 = sortedKeys.get(i + 1);
            if (mode == GradientMode.Fixed) {
                int c = mode.getColor(gc, (k0 + k1) / 2);
                graphics.fill(RenderPipelines.GUI, x + k0 * width, y, x + k1 * width, y2, c, c, c, c);
                continue;
            }
            for (int s = 0; s < steps; s++) {
                float t0 = k0 + (k1 - k0) * s / steps;
                float t1 = s == steps - 1 ? k1 : k0 + (k1 - k0) * (s + 1) / steps;
                int c0 = mode.getColor(gc, t0);
                int c1 = mode.getColor(gc, t1);
                // corners TL, BL, BR, TR
                graphics.fill(RenderPipelines.GUI, x + t0 * width, y, x + t1 * width, y2, c0, c0, c1, c1);
            }
        }
    }

    private static final int PERCEPTUAL_STEPS = 12;

    /**
     * The gradient bar (the editor dialog's bar and resource previews; the inline configurator row calls {@link #drawGradient} statically, which is why only that one kept working).
     * <p>
     * LDLib2 26.1 draws {@link com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture}s through
     * {@code GuiTextureRendererRegistry} (looked up by class, walking superclasses, falling back to a
     * renderer that only handles {@code GuiTexture} lambdas) — the interface no longer has a draw method,
     * so the 1.21-shaped {@code drawInternal} was dead code and this texture rendered nothing.
     */
    @LDLRegisterClient(name = "photon_gradient_color", registry = "ldlib2:gui_texture_renderer")
    public static final class Renderer implements RegisteredGuiTextureRenderer<GradientColorTexture, Renderer> {
        @Override
        public Class<GradientColorTexture> type() {
            return GradientColorTexture.class;
        }

        @Override
        public void draw(GradientColorTexture texture, GUIContext context, float x, float y, float width, float height) {
            TransformTextureRenderer.draw(texture, context, x, y, width, height, GradientColorTexture::drawInternal);
        }
    }
}
