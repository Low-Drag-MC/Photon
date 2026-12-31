package com.lowdragmc.photon.client.compat.iris;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.PhotonConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The way into a shader pack's picture for things the pack knows nothing about: a finished layer is laid over the
 * lit scene before the pack's bloom, exposure and tone curve, so that it takes part in all of them and still shows
 * in the colours it was drawn in. Works out by itself where in the pack that is; for packs it cannot make sense of,
 * and until it has, {@link #planned()} is null and everything goes over the finished frame instead.
 *
 * <p>Render thread only. Steps may come from any mod while a level is rendered, from {@code RenderLevelStageEvent}'s
 * {@code AFTER_SKY} on and before the world's translucents are done: then come the pack's passes, and {@code
 * AFTER_LEVEL} is too late even for the finished frame. Lower orders come first, and of the same order whatever was
 * submitted first. All of it is drawn with the matrices and the fog that were set when it was submitted.
 *
 * <p>Each step says what to do when it is <em>missed</em>, which is run with the finished frame bound, and without which
 * it is not to be seen then. That is nothing rare: the pack's pass may not come, and while the layers of all mods
 * together cover much of the picture everything goes over the frame. On its way from one to the other a layer is drawn
 * both ways in the same frame, a share of it each.
 */
public final class PackScene {
    /**
     * What Photon's effects are submitted with, all of a level's as one layer: with the first of them, which may be
     * before the translucent terrain. What is to lie beneath them needs a lower order.
     */
    public static final int EFFECTS = 0;

    /** Levels in a row without the pack's pass after which the pack is given up. */
    private static final int MISSES = 3;

    private static final Runnable NOTHING = () -> {
    };

    /** What the alpha of a layer says; its colours are always already multiplied by its coverage. */
    public enum LayerAlpha {
        /** How much of the scene the layer covers. */
        COVERAGE,
        /** How much of the scene is still seen through it. */
        SEEN_THROUGH
    }

    /**
     * Packs that render smaller than the screen have a smaller picture at that point, and their world only in the
     * lower left part of the depth buffer.
     *
     * @param width      of the picture; a layer of another size is stretched over it
     * @param depthScale edge of that part of the depth buffer, 1 for all of it
     */
    public record Plan(int width, int height, float depthScale) {
    }

    /** The pack's picture while it takes in what was submitted. */
    public interface Canvas {
        /** A texture with the picture as it is now, in the pack's own colours. The next copy takes its place. */
        int copy();

        /**
         * A texture with the picture as it is now, in the colours it will show as; above 1 where it is brighter than
         * white. A layer that puts one of them back leaves the scene as it was. The next one takes its place.
         */
        int shown();

        /**
         * Replaces the colours of the picture by what the shader puts out. With {@code photon:pack_scene.glsl} it
         * can tell what they will show as, if its json declares the samplers {@code ToneTable} and
         * {@code ToneInverse} and the uniforms {@code ToneRange} and {@code Factor}.
         */
        void draw(ShaderInstance shader);
    }

    /** Something submitted, in its place among the others. */
    @ApiStatus.Internal
    public sealed interface Step {
        int order();

        Runnable missed();
    }

    /** For the pack's picture; {@link #missed} is for the finished frame. */
    @ApiStatus.Internal
    public sealed interface Inside extends Step {
    }

    @ApiStatus.Internal
    public record Layer(int order, int colorTexture, LayerAlpha alpha, Runnable missed) implements Inside {
    }

    @ApiStatus.Internal
    public record Drawing(int order, Consumer<Canvas> drawing, Runnable missed) implements Inside {
    }

    /** Never for the pack's picture. */
    @ApiStatus.Internal
    public record Over(int order, Runnable missed) implements Step {
    }

    private static final List<Step> STEPS = new ArrayList<>();
    private static final List<Runnable> HIDING = new ArrayList<>();
    // of the level being rendered
    private static final List<Layer> DRAWN = new ArrayList<>();
    private static float drawnOver;
    private static boolean promised;
    private static boolean taken;
    private static int misses;
    private static boolean lateReported;
    private static final Set<String> REPORTED = new HashSet<>();

    private PackScene() {
    }

    /**
     * Whether what is submitted now will become part of the pack's picture. Ask in every frame there is something to
     * show: being asked is what makes Photon look at the pack at all. Never where the player has turned it off.
     */
    public static @Nullable Plan planned() {
        var plan = PhotonConfig.INSTANCE.fxInShaderPack.get() ? IrisCompat.packScenePlan() : null;
        if (plan != null) promised = true;
        return plan;
    }

    /**
     * A finished layer.
     *
     * @param colorTexture in display colours, 1 being white, multiplied by its coverage; has to stay as it is until
     *                     the level is rendered
     * @param missed       lays it over the finished frame, maybe in the same frame as it goes into the picture
     */
    public static void submit(int order, int colorTexture, LayerAlpha alpha, Runnable missed) {
        var state = DrawState.now();
        STEPS.add(new Layer(order, colorTexture, alpha, () -> state.during(missed)));
    }

    /**
     * Something that changes the picture itself, with every layer below it, instead of lying over it. Runs between the
     * pack's own passes: bind textures and programs through {@code RenderSystem} or {@code GlStateManager} only, and put
     * back any stencil state and any buffer or image binding that is changed. All else is put back afterwards.
     *
     * @param missed does the same to the finished frame, never in the same frame
     */
    public static void drawInto(int order, Consumer<Canvas> drawing, Runnable missed) {
        var state = DrawState.now();
        STEPS.add(new Drawing(order, picture -> state.during(() -> drawing.accept(picture)), () -> state.during(missed)));
    }

    /** The same, for what a layer's {@code missed} takes care of: dropped where it does not get into the picture. */
    public static void drawInto(int order, Consumer<Canvas> drawing) {
        drawInto(order, drawing, NOTHING);
    }

    /** Something for the finished frame whatever {@link #planned()} says, in its place among what ends up there. */
    public static void drawOver(int order, Runnable drawing) {
        var state = DrawState.now();
        STEPS.add(new Over(order, () -> state.during(drawing)));
    }

    /**
     * Something that hides the effects drawn with the opaque world where they are behind it, though the pack's depth
     * does not have it by then: what is laid over the pack's picture is best kept out of its depth until the pack has lit
     * its world. All other effects go by that depth, so have it there before the game draws its translucent particles.
     * For the level being rendered, and to be called before it draws any particles.
     *
     * @param depth draws the depth alone into the framebuffer bound, which is as large as the main target. Only where
     *              there are such effects, and then maybe more than once.
     */
    public static void hideEffects(Runnable depth) {
        var state = DrawState.now();
        HIDING.add(() -> state.during(depth));
    }

    /** Leaves whatever framebuffer they bind bound. */
    @ApiStatus.Internal
    public static void drawHiding() {
        for (var depth : HIDING) guarded(depth, "Could not draw what hides the effects");
    }

    /**
     * A level is about to be rendered. What is still here is of one before it in the same frame that was broken off, or
     * that a mod rendered without the game's own renderer: nothing of it belongs into this one.
     */
    @ApiStatus.Internal
    public static void onLevelStart() {
        endLevel();
        STEPS.clear();
    }

    /** What was submitted for the pack's picture, lowest first; it is the caller's to draw. */
    @ApiStatus.Internal
    public static List<Inside> take() {
        taken = true;
        misses = 0;
        return take(Inside.class);
    }

    /**
     * One of those {@linkplain #take() taken} is in the picture now.
     *
     * @param over how much of it is not, and goes over the finished frame; the same for all of them
     */
    @ApiStatus.Internal
    public static void drew(Layer layer, float over) {
        DRAWN.add(layer);
        drawnOver = over;
    }

    /** What was {@linkplain #take() taken} and did not get into the picture after all: for the finished frame then. */
    @ApiStatus.Internal
    public static void giveBack(List<Inside> steps) {
        STEPS.addAll(steps);
    }

    private static <T extends Step> List<T> take(Class<T> kind) {
        var steps = STEPS.stream().filter(kind::isInstance).map(kind::cast).sorted(Comparator.comparingInt(Step::order)).toList();
        STEPS.removeIf(kind::isInstance);
        return steps;
    }

    @ApiStatus.Internal
    public static List<Layer> layers(List<Inside> steps) {
        return steps.stream().filter(Layer.class::isInstance).map(Layer.class::cast).toList();
    }

    /** The layers that are part of the pack's picture so far, lowest first; all of them from the pack's passes on. */
    @ApiStatus.Internal
    public static List<Layer> drawnLayers() {
        return Collections.unmodifiableList(DRAWN);
    }

    /** How much of the {@link #drawnLayers()} goes over the finished frame later on, less than 1. */
    @ApiStatus.Internal
    public static float drawnOver() {
        return drawnOver;
    }

    /** How many are left for the finished frame, of any mod. */
    @ApiStatus.Internal
    public static int waiting() {
        return STEPS.size();
    }

    /** The pack is done with the level, and nothing was drawn over what it made of it yet. */
    @ApiStatus.Internal
    public static void onPackDone() {
        if (DRAWN.isEmpty()) return;
        var frame = Minecraft.getInstance().getMainRenderTarget();
        IrisCompat.packSceneShown(List.copyOf(DRAWN), frame.getColorTextureId());
        frame.bindWrite(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
    }

    /** After a level was rendered, with the finished frame in the main target. */
    @ApiStatus.Internal
    public static void onLevelRendered() {
        // something nobody was promised a place for, or that came too late for it, is no fault of the pack
        boolean missed = promised && !taken && STEPS.stream().anyMatch(Inside.class::isInstance);
        endLevel();
        if (STEPS.isEmpty()) return;
        drawOverFrame(take(Step.class));
        if (missed && ++misses >= MISSES) {
            misses = 0;
            IrisCompat.abandonPackScene("the pass it was to be drawn before did not come");
        }
    }

    /** Leaves the frame bound. */
    @ApiStatus.Internal
    public static void drawOverFrame(List<? extends Step> steps) {
        var frame = Minecraft.getInstance().getMainRenderTarget();
        for (var step : steps) {
            frame.bindWrite(true);
            guarded(step.missed(), "Could not draw over the finished frame");
        }
        frame.bindWrite(true);
    }

    /** One mod's drawing that fails is not to take the others' along. */
    private static void guarded(Runnable drawing, String failure) {
        try {
            drawing.run();
        } catch (Throwable t) {
            if (REPORTED.add(failure)) Photon.LOGGER.error("{}; this is reported once", failure, t);
        }
    }

    private static void endLevel() {
        HIDING.clear();
        DRAWN.clear();
        drawnOver = 0;
        promised = false;
        taken = false;
    }

    @ApiStatus.Internal
    public static void onFrameEnd() {
        endLevel();
        // a level render that was broken off leaves its steps behind, and so does whoever submits after it
        if (!STEPS.isEmpty() && !lateReported) {
            lateReported = true;
            Photon.LOGGER.warn("Something for the shader pack's picture is not shown: it came after the level was rendered, "
                    + "or that was broken off; this is reported once");
        }
        STEPS.clear();
        IrisCompat.onFrameEnd();
    }
}
