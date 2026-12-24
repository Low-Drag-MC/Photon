package com.lowdragmc.photon.client.compat.iris;

import com.lowdragmc.photon.Photon;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The way into a shader pack's picture for things the pack knows nothing about: a finished layer is laid over the
 * lit scene before the pack's bloom, exposure and tone curve, so that it takes part in all of them and still shows
 * in the colours it was drawn in. Works out by itself where in the pack that is; for packs it cannot make sense of,
 * and until it has, {@link #planned()} is null.
 *
 * <p>Render thread only. Layers may come from any mod and are laid over each other by their order.
 */
public final class PackScene {
    /** What Photon's effects are submitted with. */
    public static final int EFFECTS = 0;

    /** Levels in a row without the pack's pass after which the pack is given up. */
    private static final int MISSES = 3;

    /** What the alpha of a layer says; its colours are always already multiplied by its coverage. */
    public enum LayerAlpha {
        /** How much of the scene the layer covers. */
        COVERAGE,
        /** How much of the scene is still seen through it. */
        SEEN_THROUGH
    }

    /**
     * Size of the picture at that point of the pack, which is what a layer is best drawn at. Packs that render
     * smaller than the screen have a smaller one.
     */
    public record Plan(int width, int height) {
    }

    /** @param missed draws the layer in some other way, over the finished frame */
    @ApiStatus.Internal
    public record Layer(int order, int colorTexture, LayerAlpha alpha, Runnable missed) {
    }

    private static final List<Layer> LAYERS = new ArrayList<>();
    private static int misses;

    private PackScene() {
    }

    /**
     * Whether a layer submitted now will become part of the pack's picture. Ask in every frame there is something to
     * show: being asked is what makes Photon look at the pack at all.
     */
    public static @Nullable Plan planned() {
        return IrisCompat.packScenePlan();
    }

    /**
     * Only after {@link #planned()} returned something this frame, and before the level is done rendering.
     *
     * @param order        lower ones lie beneath higher ones
     * @param colorTexture in display colours, 1 being white, multiplied by its coverage; has to stay as it is until
     *                     the level is rendered
     * @param missed       called with the finished frame bound if the pack's pass did not come after all
     */
    public static void submit(int order, int colorTexture, LayerAlpha alpha, Runnable missed) {
        LAYERS.add(new Layer(order, colorTexture, alpha, missed));
    }

    /** The submitted layers, lowest first; they are the caller's to draw. */
    @ApiStatus.Internal
    public static List<Layer> takeLayers() {
        var layers = new ArrayList<>(LAYERS);
        LAYERS.clear();
        layers.sort(Comparator.comparingInt(Layer::order));
        misses = 0;
        return layers;
    }

    /** After a level was rendered, with the finished frame in the main target. */
    @ApiStatus.Internal
    public static void onLevelRendered() {
        if (LAYERS.isEmpty()) return;
        int missed = misses + 1;
        for (var layer : takeLayers()) {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
            try {
                layer.missed.run();
            } catch (Throwable t) {
                Photon.LOGGER.error("Could not draw a layer over the finished frame", t);
            }
        }
        misses = missed;
        if (misses >= MISSES) {
            misses = 0;
            IrisCompat.abandonPackScene("the pass it was to be drawn before did not come");
        }
    }

    @ApiStatus.Internal
    public static void onFrameEnd() {
        // a level render that was broken off leaves its layers behind
        LAYERS.clear();
        IrisCompat.onFrameEnd();
    }
}
