package com.lowdragmc.photon.client.compat.iris.internal;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.PackChain;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import com.lowdragmc.photon.client.compat.iris.SceneCutFinder;
import com.lowdragmc.photon.client.compat.iris.cut.CutLayer;
import com.lowdragmc.photon.client.compat.iris.cut.DistanceFade;
import com.lowdragmc.photon.client.compat.iris.cut.ExposureGuard;
import com.lowdragmc.photon.client.compat.iris.cut.PicturePlacement;
import com.lowdragmc.photon.client.compat.iris.cut.PixelReadback;
import com.lowdragmc.photon.client.compat.iris.cut.Takeover;
import com.lowdragmc.photon.client.compat.iris.cut.ToneCurve;
import com.lowdragmc.photon.client.compat.iris.cut.TonePatches;
import com.lowdragmc.photon.client.postfx.runtime.SceneBlit;
import com.lowdragmc.photon.core.mixins.iris.IrisRenderingPipelineAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.targets.RenderTargets;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.level.material.FogType;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL42;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Draws the layers of {@link PackScene} into the running pack, at the {@link SceneCutFinder}'s cut, in colours the
 * pack will show as the wanted ones. What it shows is found out by having it show it: test patches take the scene's
 * place in a square of the screen, the pack's last steps are drawn again over that square, the patches are read
 * back, and everything is put back before the pack goes on.
 *
 * <p>The finder's answer is only trusted after three checks, each of which needs a few frames: which input of the
 * tone curve pass is the picture, where in the cut's buffer that picture lies, and that the pack shows the same
 * when its tone curve is given the pixels of the cut.
 *
 * <p>Works only while somebody keeps asking for it.
 */
final class PackScreen implements AutoCloseable {

    private enum Stage {INPUT, PLACEMENT, SWAP, MEASURING, REFUSED}

    private static final int FRAMES_BETWEEN_TRIES = 10;
    private static final int TRIES = 20;
    /** Many packs fade in, or show their name first. */
    private static final int MILLIS_OF_TRYING = 20_000;
    private static final int FRAMES_BETWEEN_FACTORS = 30;
    /** Without anybody asking. */
    private static final int FRAMES_AWAKE = 120;

    private static final float LEAST_RESPONSE = 0.4f;
    private static final float LEAST_LIKENESS = 0.8f;
    private static final float SAME = 4f / 255f;
    private static final float ALIKE = 16f / 255f;
    private static final float DARK = 8f / 255f;
    /** Fog and bloom, which come after the cut, may be all there is to see of such a picture. */
    private static final float DIM = 32f / 255f;
    /** In stops. Less than this is what the pack added between the cut and the tone curve, not a factor. */
    private static final double LEAST_FACTOR = 0.2;
    private static final float LARGEST_SHARE_ERROR = 0.01f;

    private final RenderTargets targets;
    private final SceneCutFinder.@Nullable Cut cut;
    /** The half of the cut's buffer that holds the scene. */
    private boolean cutIsAlt;
    private @Nullable PackDisplay display;

    private Stage stage = Stage.INPUT;
    private String reason = "";
    private int frame;
    private int unasked;
    private int tooSmall;
    private int nextTry;
    private int tries;
    private long firstTry;
    private boolean trying;

    /** Another one whenever it is too dark there to compare anything. */
    private int place = PackStep.MIDDLE;
    private boolean isDim;
    private int sceneInput = -1;
    private float share = 1;
    private float factor = 1;
    private PicturePlacement.Gain gain = PicturePlacement.Gain.UNKNOWN;

    private final PixelReadback readback = new PixelReadback();
    /** Looking for the picture's place takes a few milliseconds, too many for one frame. */
    private @Nullable CompletableFuture<PicturePlacement> placement;
    private @Nullable HDRTarget report;
    private @Nullable HDRTarget cutPixels;

    private final ExposureGuard guard = new ExposureGuard();
    private final ToneMeter meter = new ToneMeter(guard);
    private final TextureCopy sceneCopy = new TextureCopy();
    private final Takeover takeover = new Takeover();
    /** Only while one fades into the other. */
    private final TextureCopy frameCopy = new TextureCopy();
    private @Nullable HDRTarget shown;
    /** The picture as if all of it was near, see {@link DistanceFade}, and what it was made from. */
    private @Nullable HDRTarget near;
    private boolean isNear;
    private final TextureCopy farCopy = new TextureCopy();
    private final PixelReadback glowReadback = new PixelReadback();
    private @Nullable HDRTarget glow;
    private boolean drawingFailed;
    /** There is something of ours in the picture of this frame. */
    private boolean isChanged;

    private final PackScene.Canvas canvas = new PackScene.Canvas() {
        @Override
        public int copy() {
            return sceneCopy.take(texture(), 0, 0, pictureWidth(), pictureHeight());
        }

        private int texture() {
            return isNear ? near.getColorTextureId() : sceneTexture();
        }

        @Override
        public int shown() {
            int width = pictureWidth(), height = pictureHeight();
            if (shown == null || shown.width != width || shown.height != height) {
                destroy(shown);
                shown = new HDRTarget(width, height, GL11.GL_LINEAR, false);
            }
            var shader = PhotonShaders.getCutShownShader();
            shader.setSampler("Scene", texture());
            draw(shader, shown.frameBufferId);
            return shown.getColorTextureId();
        }

        @Override
        public void draw(ShaderInstance shader) {
            draw(shader, isNear ? near.frameBufferId : IrisCompositeFbo.get(sceneTexture()));
        }

        private void draw(ShaderInstance shader, int framebuffer) {
            meter.bind(shader);
            shader.safeGetUniform("Factor").set(factor);
            TonePatches.draw(shader, framebuffer, 0, 0, pictureWidth(), pictureHeight(), false);
        }
    };

    PackScreen(IrisRenderingPipeline pipeline, @Nullable PackChain chain, SceneCutFinder.@Nullable Result found) {
        targets = ((IrisRenderingPipelineAccessor) pipeline).photon$renderTargets();
        cut = found == null ? null : found.cut();
        if (chain == null || found == null) {
            refuse("its passes could not be read");
        } else if (cut == null || found.display() == null) {
            refuse(found.reason());
        } else if (!TextureCopy.supported()) {
            refuse("the graphics driver cannot copy between textures");
        } else if (!PhotonShaders.canDrawIntoPacks()) {
            refuse("Photon's own shaders for it do not compile");
        } else {
            try {
                cutIsAlt = CompositeCutRegistry.readsFromAltAt(pipeline, cut.pass()).contains(cut.colortex());
                display = new PackDisplay(pipeline, chain, found.display());
            } catch (Throwable t) {
                refuse(t);
            }
        }
    }

    /** Null until everything is known. Asking keeps it awake. */
    PackScene.@Nullable Plan plan() {
        unasked = 0;
        return isReady() ? new PackScene.Plan(pictureWidth(), pictureHeight(), share) : null;
    }

    private boolean isReady() {
        return stage == Stage.MEASURING && meter.ready() && !(meter.fade().isThick() && isFadedAtCut())
                && PackStep.fits() && PhotonShaders.canDrawIntoPacks()
                && PhotonConfig.INSTANCE.fxInShaderPack.get();
    }

    boolean isRefused() {
        return stage == Stage.REFUSED;
    }

    private void fallAsleep() {
        meter.restart();
        readback.close();
        placement = null;
        glowReadback.close();
        takeover.forget();
        tries = 0;
        sceneCopy.close();
        frameCopy.close();
        farCopy.close();
        near = destroy(near);
        shown = destroy(shown);
        display.freeCopies();
        report = destroy(report);
        cutPixels = destroy(cutPixels);
        glow = destroy(glow);
    }

    private int pictureWidth() {
        return Math.max(1, Math.round(targets.get(cut.colortex()).getWidth() * share));
    }

    private int pictureHeight() {
        return Math.max(1, Math.round(targets.get(cut.colortex()).getHeight() * share));
    }

    boolean wants(String pass) {
        return stage != Stage.REFUSED && unasked <= FRAMES_AWAKE && display != null
                && (pass.equals(cut.pass()) || display.stepAt(pass) >= 0)
                && PhotonShaders.canDrawIntoPacks(); // a resource reload may break them
    }

    /** At one of the {@link #wants wanted} cuts, the pack's buffers as {@code pass} is about to read them. */
    void beforePass(String pass) {
        try {
            // Iris only waits for image stores that are sampled or loaded next, not for ones that are copied or drawn over
            if (GL.getCapabilities().glMemoryBarrier != 0) {
                GL42.glMemoryBarrier(GL42.GL_TEXTURE_UPDATE_BARRIER_BIT | GL42.GL_FRAMEBUFFER_BARRIER_BIT);
            }
            if (pass.equals(cut.pass())) atCut();
            if (!PackStep.fits() || unasked > FRAMES_AWAKE) return;
            int step = display.stepAt(pass);
            if (step == 0) {
                atFirstStep();
            } else if (step > 0 && stage == Stage.MEASURING) {
                meter.measure(display.step(step), false, step == display.steps() - 1);
            }
        } catch (Throwable t) {
            try {
                display.end();
            } finally {
                refuse(t);
            }
        }
    }

    /**
     * The pack is done, and these layers are part of what is on the screen. The caller sets up again what it needs to draw.
     *
     * @param screen the finished frame
     */
    void shown(List<PackScene.Layer> layers, int screen) {
        // with some of them missing nothing can be told by what came of them
        if (stage != Stage.MEASURING || takeover.isFading()) return;
        try {
            meter.shown(layers, screen);
        } catch (Throwable t) {
            refuse(t);
        }
    }

    private void atCut() {
        frame++;
        if (++unasked > FRAMES_AWAKE) {
            fallAsleep();
            return;
        }
        readback.poll();
        glowReadback.poll();
        if (placement != null && placement.isDone()) {
            var found = placement.join();
            placement = null;
            if (stage == Stage.PLACEMENT) placed(found);
            else followFactor(found);
        }
        trying = frame >= nextTry && readback.idle() && placement == null;
        if (!PackStep.fits()) {
            // the level may be drawn small once in between, for a preview
            if (++tooSmall > FRAMES_AWAKE) meter.restart();
            return;
        }
        tooSmall = 0;
        isChanged = false;
        // a pack that renders smaller has its depth in a part of the texture only
        meter.at(display.depthTexture(), share == 1, CapturedRenderingState.INSTANCE.getGbufferProjection());
        if (isReady()) takeIn();
        else guard.putNothingIn(Util.getMillis());
        if (!trying) return;
        if (stage == Stage.PLACEMENT || stage == Stage.MEASURING) {
            report = ToneMeter.target(report, PicturePlacement.REPORT_WIDTH, PicturePlacement.REPORT_HEIGHT);
            PicturePlacement.drawCut(sceneTexture(), report);
        } else if (stage == Stage.SWAP) {
            cutPixels = ToneMeter.target(cutPixels, TonePatches.SIZE, TonePatches.SIZE);
            TonePatches.drawPicture(cutPixels.frameBufferId, 0, 0, sceneTexture(), PackStep.x(place),
                    PackStep.y(place), share, factor);
        }
    }

    private int sceneTexture() {
        return CompositeCutRegistry.half(targets, cut.colortex(), cutIsAlt);
    }

    private void takeIn() {
        var steps = PackScene.take();
        var layers = PackScene.layers(steps);
        long now = Util.getMillis();
        if (layers.isEmpty()) takeover.nothing(now);
        float over = layers.isEmpty() ? 0 : takeover.share(now);
        if (!takeover.isFading()) frameCopy.close();
        if (over == 1) {
            PackScene.giveBack(steps);
            // last of all, for some of them are only drawn on the way there
            PackScene.drawOver(Integer.MAX_VALUE, () -> lookOver(layers));
            guard.putNothingIn(Util.getMillis());
            return;
        }
        isChanged = !steps.isEmpty();
        int done = 0;
        try {
            if (isChanged && meter.fade().matters() && isFadedAtCut()) bringNear();
            for (var step : steps) {
                switch (step) {
                    case PackScene.Layer layer -> {
                        CutLayer.draw(layer, canvas, over);
                        PackScene.drew(layer, over);
                    }
                    case PackScene.Drawing drawing -> draw(drawing);
                }
                done++;
            }
        } finally {
            if (isNear) putBack();
            if (done < steps.size()) PackScene.giveBack(steps.subList(done, steps.size()));
        }
        if (layers.isEmpty()) {
            guard.putNothingIn(Util.getMillis());
            return;
        }
        // before anything else gets there
        if (over > 0) PackScene.drawOver(Integer.MIN_VALUE, () -> fade(layers, over));
        var light = guard.putIn();
        look(layers, pixels -> guard.readBack(light, CutLayer.glow(pixels, over), Util.getMillis()));
    }

    /** A pack that brightens what is far only behind the cut will do that to the layers as well. */
    private boolean isFadedAtCut() {
        return gain != PicturePlacement.Gain.AFTER_CUT;
    }

    /** From here on the {@link #canvas} is the picture as if all of it was near. */
    private void bringNear() {
        near = ToneMeter.target(near, pictureWidth(), pictureHeight());
        farCopy.take(sceneTexture(), 0, 0, near.width, near.height);
        drawNear(near.frameBufferId, false);
        isNear = true;
    }

    private void putBack() {
        isNear = false;
        drawNear(IrisCompositeFbo.get(sceneTexture()), true);
    }

    private void drawNear(int framebuffer, boolean back) {
        var shader = PhotonShaders.getCutNearShader();
        shader.setSampler("Scene", farCopy.texture());
        shader.setSampler("Near", back ? near.getColorTextureId() : 0);
        shader.safeGetUniform("Back").set(back ? 1 : 0);
        meter.fade().bind(shader);
        TonePatches.draw(shader, framebuffer, 0, 0, near.width, near.height, false);
    }

    /**
     * The frame already has the rest of them as the pack shows it, and all that was done to the picture itself: a second
     * time, it would be bent twice as far.
     */
    private void fade(List<PackScene.Layer> layers, float over) {
        if (stage != Stage.MEASURING) return;
        var frame = Minecraft.getInstance().getMainRenderTarget();
        int before = frameCopy.take(frame.getColorTextureId(), 0, 0, frame.width, frame.height);
        PackScene.drawOverFrame(layers);
        SceneBlit.fadeToBound(before, 1 - over);
    }

    /** The level is over, and so may be all there was for this pack. */
    private void lookOver(List<PackScene.Layer> layers) {
        if (stage != Stage.MEASURING) return;
        look(layers, pixels -> {
        });
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
    }

    private void look(List<PackScene.Layer> layers, Consumer<float[]> alsoFor) {
        glow = ToneMeter.target(glow, CutLayer.GLOW_WIDTH, CutLayer.GLOW_HEIGHT * layers.size());
        for (int i = 0; i < layers.size(); i++) CutLayer.drawSmall(layers.get(i), glow, i);
        glowReadback.request(glow, pixels -> {
            takeover.look(CutLayer.covered(pixels));
            alsoFor.accept(pixels);
        });
    }

    /** One that fails is no reason to give the pack up for all the others. */
    private void draw(PackScene.Drawing drawing) {
        try {
            drawing.drawing().accept(canvas);
        } catch (Throwable t) {
            if (!drawingFailed) Photon.LOGGER.error("Could not change the shader pack's picture; this is reported once", t);
            drawingFailed = true;
        } finally {
            // what the steps after it do not set themselves
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
            RenderSystem.disableCull();
            RenderSystem.disableScissor();
            RenderSystem.disablePolygonOffset();
        }
    }

    private void atFirstStep() {
        switch (stage) {
            case INPUT -> {
                if (trying) showInputs();
            }
            case PLACEMENT -> {
                if (!meter.settleFade(display.first(sceneInput)) || !trying) return;
                PicturePlacement.drawShown(display.input(sceneInput), meter.fade(), report);
                var step = display.first(sceneInput);
                step.input(place);
                step.draw();
                step.gather(report, PicturePlacement.PATCHES);
                step.end();
                readback.request(report, pixels -> {
                    isDim = TonePatches.brightness(pixels, PicturePlacement.PATCHES) < DIM;
                    place(() -> PicturePlacement.of(pixels));
                });
            }
            case SWAP -> {
                if (trying) showSwap();
            }
            case MEASURING -> {
                if (trying) {
                    PicturePlacement.drawShown(display.input(sceneInput), meter.fade(), report);
                    readback.request(report, pixels -> {
                        var known = gain;
                        place(() -> PicturePlacement.at(share, known, pixels));
                    });
                    nextTry = frame + FRAMES_BETWEEN_FACTORS;
                }
                meter.plan(isChanged);
                meter.measure(display.first(sceneInput), true, display.steps() == 1);
            }
            default -> {
            }
        }
    }

    // ---- which input is the picture

    private void showInputs() {
        if (!display.isAsLargeAsScreen(cut.colortex())) {
            tryAgain(() -> "colortex" + cut.colortex() + " is not as large as the screen");
            return;
        }
        if (!display.staysAsLargeAsScreen()) {
            tryAgain(() -> "the picture is not as large as the screen from " + display.pass() + " on");
            return;
        }
        var inputs = display.inputs().stream().filter(display::isAsLargeAsScreen).toList();
        if (inputs.isEmpty()) {
            tryAgain(() -> display.pass() + " reads nothing that is as large as the screen");
            return;
        }
        report = ToneMeter.target(report, TonePatches.COLUMNS, TonePatches.COLUMNS * inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            var step = display.first(inputs.get(i));
            TonePatches.drawGreys(step.input(PackStep.MIDDLE), PackStep.x(PackStep.MIDDLE), PackStep.y(PackStep.MIDDLE));
            step.drawNear();
            step.gather(report, i * TonePatches.COUNT);
            step.end();
        }
        readback.request(report, pixels -> inputsShown(pixels, inputs));
    }

    private void inputsShown(float[] pixels, List<Integer> inputs) {
        int best = -1, shown = 0;
        float most = LEAST_RESPONSE;
        for (int i = 0; i < inputs.size(); i++) {
            float response = ToneCurve.response(pixels, i * TonePatches.COUNT);
            if (response > LEAST_RESPONSE) shown++;
            if (response > most) {
                most = response;
                best = i;
            }
        }
        if (shown == 0) {
            tryAgain(() -> "nothing " + display.pass() + " reads shows on the screen");
        } else if (shown > 1) {
            tryAgain(() -> display.pass() + " shows several of its inputs");
        } else {
            sceneInput = inputs.get(best);
            advance(Stage.PLACEMENT);
        }
    }

    // ---- where in the cut's buffer the picture lies

    private void place(Supplier<PicturePlacement> search) {
        placement = CompletableFuture.supplyAsync(search, Util.backgroundExecutor());
    }

    private void placed(PicturePlacement placement) {
        if (placement.isEven()) {
            pause();
        } else if (placement.likeness() < LEAST_LIKENESS) {
            elsewhere();
            if (isDim) pause();
            else tryAgain(() -> "colortex" + cut.colortex() + " before " + cut.pass() + " is not the picture on the screen");
        } else {
            share = exactShare(placement.share());
            gain = placement.gain();
            factor = isFactor(placement.factor(), LEAST_FACTOR) ? placement.factor() : 1;
            advance(Stage.SWAP);
        }
    }

    /** What is found is a texel or two off; a pack with an option for it says it exactly. */
    private static float exactShare(float found) {
        float wanted = IrisCompat.gbufferRenderScale();
        return Math.abs(found - wanted) <= LARGEST_SHARE_ERROR ? wanted : found;
    }

    private static boolean isFactor(float found, double least) {
        return Math.abs(Math.log(found) / Math.log(2)) >= least;
    }

    /** It may be an exposure, which changes. One that comes and goes at the least would be seen to. */
    private void followFactor(PicturePlacement placement) {
        if (placement.isEven() || placement.likeness() < LEAST_LIKENESS) return;
        if (placement.gain() != PicturePlacement.Gain.UNKNOWN) gain = placement.gain();
        double least = factor == 1 ? LEAST_FACTOR : LEAST_FACTOR / 2;
        factor = isFactor(placement.factor(), least) ? (factor + placement.factor()) / 2 : 1;
    }

    // ---- whether the pack shows the same when it is given the cut's pixels

    private void showSwap() {
        int drawn = 0, again = TonePatches.COUNT, swapped = 2 * TonePatches.COUNT;
        report = ToneMeter.target(report, TonePatches.COLUMNS, TonePatches.COLUMNS * 3);
        var step = display.first(sceneInput);
        int framebuffer = step.input(place);
        if (display.isDrawn()) step.gather(report, drawn);
        step.draw();
        step.gather(report, again);
        TonePatches.drawPicture(framebuffer, PackStep.x(place), PackStep.y(place), cutPixels.getColorTextureId(),
                0, 0, 1, 1);
        // the cut has yet to get the light that is taken off what is far
        if (gain == PicturePlacement.Gain.AFTER_CUT) step.drawNear();
        else step.draw();
        step.gather(report, swapped);
        step.end();
        readback.request(report, pixels -> {
            float brightness = TonePatches.brightness(pixels, again);
            if (brightness < DARK) {
                elsewhere();
                pause();
            } else if (display.isDrawn() && TonePatches.difference(pixels, again, drawn) > SAME) {
                tryAgain(() -> display.pass() + " shows something else when it is drawn again");
            } else if (TonePatches.difference(pixels, again, swapped) > Math.min(ALIKE, brightness / 2)) {
                tryAgain(() -> "the colours of colortex" + cut.colortex() + " before " + cut.pass() + " are not the ones it shows");
            } else {
                advance(Stage.MEASURING);
                cutPixels = destroy(cutPixels);
            }
        });
    }

    // ---- progress

    private void advance(Stage next) {
        stage = next;
        tries = 0;
        nextTry = 0;
    }

    private void elsewhere() {
        place = (place + 1) % PackStep.PLACES;
    }

    /** Nothing could be told from what there is to see. */
    private void pause() {
        nextTry = frame + FRAMES_BETWEEN_TRIES;
    }

    private void tryAgain(Supplier<String> problem) {
        if (Minecraft.getInstance().gameRenderer.getMainCamera().getFluidInCamera() != FogType.NONE) {
            // many packs bend the picture there: that nothing is in its place says nothing about the pack
            pause();
            return;
        }
        if (tries++ == 0) firstTry = Util.getMillis();
        if (tries >= TRIES && Util.getMillis() - firstTry >= MILLIS_OF_TRYING) refuse(problem.get());
        else pause();
    }

    private void refuse(Throwable t) {
        if (t instanceof UnsupportedOperationException) {
            refuse(t.getMessage());
        } else {
            Photon.LOGGER.error("Could not draw into this shader pack", t);
            refuse("an error, see the log");
        }
    }

    void refuse(String reason) {
        if (stage == Stage.REFUSED) return;
        this.reason = reason;
        close();
        Photon.LOGGER.info("Nothing will be drawn into this shader pack's own picture: {}", reason);
    }

    @Override
    public String toString() {
        return switch (stage) {
            case REFUSED -> "not possible: " + reason;
            case MEASURING -> "%sbefore %s into colortex%d (%.0f%% of it, x%.2f, gain %s), %s, %s".formatted(
                    meter.ready() ? "" : "not yet, ", cut.pass(), cut.colortex(), share * 100, factor, gain, takeover, meter);
            default -> "checking (" + stage + ", try " + (tries + 1) + ")";
        };
    }

    @Override
    public void close() {
        stage = Stage.REFUSED;
        readback.close();
        glowReadback.close();
        meter.close();
        sceneCopy.close();
        frameCopy.close();
        farCopy.close();
        near = destroy(near);
        shown = destroy(shown);
        if (display != null) display.close();
        report = destroy(report);
        cutPixels = destroy(cutPixels);
        glow = destroy(glow);
    }

    private static @Nullable HDRTarget destroy(@Nullable HDRTarget target) {
        if (target != null) target.destroyBuffers();
        return null;
    }
}
