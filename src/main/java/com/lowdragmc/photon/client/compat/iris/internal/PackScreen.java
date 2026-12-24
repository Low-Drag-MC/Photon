package com.lowdragmc.photon.client.compat.iris.internal;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.compat.iris.PackChain;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import com.lowdragmc.photon.client.compat.iris.SceneCutFinder;
import com.lowdragmc.photon.client.compat.iris.cut.CutLayer;
import com.lowdragmc.photon.client.compat.iris.cut.PicturePlacement;
import com.lowdragmc.photon.client.compat.iris.cut.PixelReadback;
import com.lowdragmc.photon.client.compat.iris.cut.ToneCurve;
import com.lowdragmc.photon.client.compat.iris.cut.TonePatches;
import com.lowdragmc.photon.core.mixins.iris.IrisRenderingPipelineAccessor;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.targets.RenderTargets;
import org.jetbrains.annotations.Nullable;

import java.util.List;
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
    /** Without anybody asking. */
    private static final int FRAMES_AWAKE = 120;

    private static final float LEAST_RESPONSE = 0.4f;
    private static final float LEAST_LIKENESS = 0.8f;
    /** In stops. Before a wall or an even sky anything lies anywhere. */
    private static final float LEAST_CONTRAST = 0.25f;
    private static final float SAME = 4f / 255f;
    private static final float ALIKE = 16f / 255f;
    private static final float DARK = 8f / 255f;
    /** In stops. Less than this is what the pack added between the cut and the tone curve, not a factor. */
    private static final double LEAST_FACTOR = 0.2;

    private final RenderTargets targets;
    private final SceneCutFinder.@Nullable Cut cut;
    /** The half of the cut's buffer that holds the scene. */
    private boolean cutIsAlt;
    private @Nullable PackDisplay display;

    private Stage stage = Stage.INPUT;
    private String reason = "";
    private int frame;
    private int unasked;
    private int nextTry;
    private int tries;
    private boolean trying;

    private int sceneInput = -1;
    private float share = 1;
    private float factor = 1;

    private final PixelReadback readback = new PixelReadback();
    private @Nullable HDRTarget report;
    private @Nullable HDRTarget cutPixels;

    private final ToneMeter meter = new ToneMeter();
    private final TextureCopy sceneCopy = new TextureCopy();
    private final PixelReadback glowReadback = new PixelReadback();
    private @Nullable HDRTarget glow;
    private boolean glowing;

    PackScreen(IrisRenderingPipeline pipeline, @Nullable PackChain chain, SceneCutFinder.@Nullable Result found) {
        targets = ((IrisRenderingPipelineAccessor) pipeline).photon$renderTargets();
        cut = found == null ? null : found.cut();
        if (chain == null || found == null) {
            refuse("its passes could not be read");
        } else if (cut == null || found.display() == null) {
            refuse(found.reason());
        } else if (!TextureCopy.supported()) {
            refuse("the graphics driver cannot copy between textures");
        } else {
            try {
                cutIsAlt = CompositeCutRegistry.readsFromAltAt(pipeline, cut.pass()).contains(cut.colortex());
                display = new PackDisplay(pipeline, chain, found.display());
            } catch (UnsupportedOperationException e) {
                refuse(e.getMessage());
            }
        }
    }

    /** Null until everything is known. Asking keeps it awake. */
    PackScene.@Nullable Plan plan() {
        if (unasked > FRAMES_AWAKE) sleepOver();
        unasked = 0;
        return isReady() ? new PackScene.Plan(pictureWidth(), pictureHeight()) : null;
    }

    private boolean isReady() {
        return stage == Stage.MEASURING && meter.ready() && PackStep.fits();
    }

    private void sleepOver() {
        meter.restart();
        glowReadback.close();
        glowing = false;
    }

    private int pictureWidth() {
        return Math.max(1, Math.round(targets.get(cut.colortex()).getWidth() * share));
    }

    private int pictureHeight() {
        return Math.max(1, Math.round(targets.get(cut.colortex()).getHeight() * share));
    }

    boolean wants(String pass) {
        return stage != Stage.REFUSED && unasked <= FRAMES_AWAKE && display != null
                && (pass.equals(cut.pass()) || display.stepAt(pass) >= 0);
    }

    /** At one of the {@link #wants wanted} cuts, the pack's buffers as {@code pass} is about to read them. */
    void beforePass(String pass) {
        try {
            if (pass.equals(cut.pass())) atCut();
            if (!PackStep.fits()) return;
            int step = display.stepAt(pass);
            if (step == 0) {
                atFirstStep();
            } else if (step > 0 && stage == Stage.MEASURING) {
                meter.measure(display.step(step), false, step == display.steps() - 1);
            }
        } catch (Throwable t) {
            Photon.LOGGER.error("Could not draw into this shader pack", t);
            if (display != null) display.end();
            refuse("an error, see the log");
        }
    }

    private void atCut() {
        frame++;
        unasked++;
        readback.poll();
        glowReadback.poll();
        trying = frame >= nextTry && readback.idle();
        if (!PackStep.fits()) {
            meter.restart();
            return;
        }
        int scene = sceneTexture();
        if (trying && stage == Stage.PLACEMENT) {
            report = ToneMeter.target(report, PicturePlacement.REPORT_WIDTH, PicturePlacement.REPORT_HEIGHT);
            PicturePlacement.drawCut(scene, report);
        } else if (trying && stage == Stage.SWAP) {
            cutPixels = ToneMeter.target(cutPixels, TonePatches.SIZE, TonePatches.SIZE);
            TonePatches.drawPicture(cutPixels.frameBufferId, 0, 0, scene, PackStep.x(PackStep.MIDDLE), PackStep.y(PackStep.MIDDLE),
                    share, factor);
        } else if (isReady()) {
            drawLayers(scene);
        }
    }

    private int sceneTexture() {
        return CompositeCutRegistry.half(targets, cut.colortex(), cutIsAlt);
    }

    private void drawLayers(int scene) {
        var layers = PackScene.takeLayers();
        if (layers.isEmpty()) {
            if (!glowing) meter.setAttention(1);
            glowing = false;
            return;
        }
        int width = pictureWidth(), height = pictureHeight();
        for (var layer : layers) {
            int copy = sceneCopy.take(scene, 0, 0, width, height);
            CutLayer.draw(IrisCompositeFbo.get(scene), width, height, copy, layer, factor, meter::bind);
        }
        glowing = true;
        if (!glowReadback.idle()) return;
        glow = ToneMeter.target(glow, CutLayer.GLOW_WIDTH, CutLayer.GLOW_HEIGHT * layers.size());
        for (int i = 0; i < layers.size(); i++) CutLayer.drawSmall(layers.get(i), glow, i);
        glowReadback.request(glow, pixels -> meter.setAttention(CutLayer.exposureLeft(pixels)));
    }

    private void atFirstStep() {
        switch (stage) {
            case INPUT -> {
                if (trying) showInputs();
            }
            case PLACEMENT -> {
                if (!trying) return;
                PicturePlacement.drawShown(display.input(sceneInput), report);
                readback.request(report, this::placed);
            }
            case SWAP -> {
                if (trying) showSwap();
            }
            case MEASURING -> {
                meter.plan();
                meter.measure(display.first(sceneInput), true, display.steps() == 1);
            }
            default -> {
            }
        }
    }

    // ---- which input is the picture

    private void showInputs() {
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
            step.draw();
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

    private void placed(float[] pixels) {
        var placement = PicturePlacement.of(pixels);
        if (placement.contrast() < LEAST_CONTRAST) {
            pause();
        } else if (placement.likeness() < LEAST_LIKENESS) {
            tryAgain(() -> "colortex" + cut.colortex() + " before " + cut.pass() + " is not the picture on the screen");
        } else {
            share = placement.share();
            factor = Math.abs(Math.log(placement.factor()) / Math.log(2)) < LEAST_FACTOR ? 1 : placement.factor();
            advance(Stage.SWAP);
        }
    }

    // ---- whether the pack shows the same when it is given the cut's pixels

    private void showSwap() {
        int drawn = 0, again = TonePatches.COUNT, swapped = 2 * TonePatches.COUNT;
        report = ToneMeter.target(report, TonePatches.COLUMNS, TonePatches.COLUMNS * 3);
        var step = display.first(sceneInput);
        int framebuffer = step.input(PackStep.MIDDLE);
        if (display.isDrawn()) step.gather(report, drawn);
        step.draw();
        step.gather(report, again);
        TonePatches.drawPicture(framebuffer, PackStep.x(PackStep.MIDDLE), PackStep.y(PackStep.MIDDLE), cutPixels.getColorTextureId(),
                0, 0, 1, 1);
        step.draw();
        step.gather(report, swapped);
        step.end();
        readback.request(report, pixels -> {
            if (TonePatches.medianBrightness(pixels, again) < DARK) {
                pause();
            } else if (display.isDrawn() && TonePatches.medianDifference(pixels, drawn, again) > SAME) {
                tryAgain(() -> display.pass() + " shows something else when it is drawn again");
            } else if (TonePatches.medianDifference(pixels, again, swapped) > ALIKE) {
                tryAgain(() -> "the colours of colortex" + cut.colortex() + " before " + cut.pass() + " are not the ones it shows");
            } else {
                advance(Stage.MEASURING);
                report = destroy(report);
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

    /** Nothing could be told from what there is to see. */
    private void pause() {
        nextTry = frame + FRAMES_BETWEEN_TRIES;
    }

    private void tryAgain(Supplier<String> problem) {
        if (++tries >= TRIES) refuse(problem.get());
        else pause();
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
            case MEASURING -> "%sbefore %s into colortex%d (%.0f%% of it, x%.2f), %s".formatted(meter.ready() ? "" : "not yet, ",
                    cut.pass(), cut.colortex(), share * 100, factor, meter);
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
