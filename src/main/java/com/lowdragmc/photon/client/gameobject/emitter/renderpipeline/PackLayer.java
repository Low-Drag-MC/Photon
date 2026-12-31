package com.lowdragmc.photon.client.gameobject.emitter.renderpipeline;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.UISurface;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.IrisCompositeMode;
import com.lowdragmc.photon.client.compat.iris.IrisFrameTarget;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import com.lowdragmc.photon.client.light.DynamicLightRenderer;
import com.lowdragmc.photon.client.postfx.runtime.SceneBlit;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.ObjIntConsumer;

/**
 * The effects of one level render under a shader pack, where they are not drawn along with its own particles
 * ({@link IrisCompositeMode#AFTER_PACK}). Both queues draw into one layer, which becomes part of the pack's picture,
 * see {@link PackScene}, or lies over the finished frame where that cannot be.
 *
 * <p>Its depth is a copy of the pack's rather than the pack's itself: packs may draw their world into a corner of
 * that and enlarge only the colours, soft particles read it while the layer is drawn, and an effect that writes depth
 * would leave the pack with a surface it knows no colour for.
 */
@OnlyIn(Dist.CLIENT)
final class PackLayer {
    /** Frames without effects after which the target is given back. */
    private static final int IDLE_FRAMES = 600;
    /**
     * Nearer than which only the hands are: Iris draws them into the eighth of the depth around the middle, and of the
     * world only what is within an eighth of a block of the eye comes that near.
     */
    private static final float HAND_DEPTH = 0.5625f;

    private static @Nullable HDRTarget target;
    private static int idleFrames;

    // of the level being drawn, until the layer is where it belongs
    private static boolean started;
    private static boolean submitted;
    private static boolean inside;
    private static float depthScale = 1;
    private static boolean bloomOverFrame;
    private static boolean failureReported;
    private static int packDepth;
    private static @Nullable RenderTarget onto;
    private static final List<ObjIntConsumer<HDRTarget>> HELD = new ArrayList<>();

    private PackLayer() {
    }

    /**
     * The layer with the pack's depth as it is now, bound with a viewport over all of it.
     *
     * @param opaque whether it is for the effects drawn with the opaque world
     */
    static HDRTarget begin(IrisFrameTarget pack, int width, int height, boolean opaque) {
        idleFrames = 0;
        target = RenderPassPipeline.resize(target, width, height, true);
        target.bindWrite(true);
        if (!started) {
            started = true;
            var plan = PackScene.planned();
            inside = plan != null;
            depthScale = plannedDepthScale();
            GlStateManager._colorMask(true, true, true, true);
            GlStateManager._depthMask(true);
            GlStateManager._clearColor(0f, 0f, 0f, 0f);
            GlStateManager._clearDepth(1);
            GlStateManager._clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        }
        packDepth = pack.depthTexture();
        // an effect of the queue before may stand nearer than anything the pack has drawn since
        if (packDepth != 0) SceneBlit.fillDepth(packDepth, depthScale, GL11.GL_LESS);
        if (opaque) {
            PackScene.drawHiding();
            // as the game has it while it draws its particles
            target.bindWrite(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.enableCull();
            Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
        }
        return target;
    }

    /**
     * Once the pack has drawn the hands, which it does after the opaque world: takes the effects drawn with that away
     * again where a hand is, over which the layer would go. Not where water has come before them since, through which
     * they are to be seen.
     */
    static void hideBehindHands() {
        if (!started || target == null || packDepth == 0) return;
        int framebuffer = GlStateManager.getBoundFramebuffer();
        int x = GlStateManager.Viewport.x(), y = GlStateManager.Viewport.y();
        int width = GlStateManager.Viewport.width(), height = GlStateManager.Viewport.height();
        target.bindWrite(true);
        SceneBlit.clearBehindNearer(packDepth, depthScale, HAND_DEPTH);
        // Iris looks at which RenderTarget was bound last to tell whether the game is drawing its world
        UISurface.currentTarget().bindWrite(false);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        RenderSystem.viewport(x, y, width, height);
    }

    /** Whether the pack's depth can stand for the layer's where it is only read. */
    static boolean depthLinesUp() {
        return depthScale == 1;
    }

    /** The part of the pack's depth textures it renders into, also before the layer is begun. */
    static float plannedDepthScale() {
        var plan = PackScene.planned();
        return plan != null ? plan.depthScale() : IrisCompat.gbufferRenderScale();
    }

    /**
     * Something to draw into the layer once there is a lit scene for it to read, which it gets as a texture in display
     * colours. Everything that comes after it has to be held as well, since it lies over it.
     */
    static void hold(ObjIntConsumer<HDRTarget> drawing) {
        HELD.add(drawing);
    }

    static boolean isHolding() {
        return !HELD.isEmpty();
    }

    private static void drawHeld(IntSupplier scene) {
        if (HELD.isEmpty() || target == null) return;
        var drawings = List.copyOf(HELD);
        HELD.clear();
        int texture = scene.getAsInt();
        for (var drawing : drawings) {
            try {
                drawing.accept(target, texture);
            } catch (Throwable t) {
                if (!failureReported) Photon.LOGGER.error("Could not draw effects that read the scene; this is reported once", t);
                failureReported = true;
            }
        }
    }

    /** After every build; the pack gets whatever is in the layer by the time it takes it. */
    static void submit(boolean bloom) {
        bloomOverFrame = bloom;
        if (submitted || target == null) return;
        submitted = true;
        if (!inside) {
            PackScene.drawOver(PackScene.EFFECTS, PackLayer::drawOverFrame);
            return;
        }
        PackScene.drawInto(PackScene.EFFECTS, scene -> {
            int lit = DynamicLightRenderer.lightPackPicture(scene::shown, isHolding());
            drawHeld(() -> lit);
        });
        PackScene.submit(PackScene.EFFECTS, target.getColorTextureId(), PackScene.LayerAlpha.COVERAGE, PackLayer::drawOverFrame);
        PackScene.drawInto(PackScene.EFFECTS, scene -> {
            // whatever is still drawn in this level comes too late for this layer
            endLevel();
            if (target != null) StackedDistortion.bend(scene, target.getDepthTextureId());
        });
    }

    private static void drawOverFrame() {
        if (target == null) return;
        drawHeld(() -> UISurface.currentTarget().getColorTextureId());
        RenderPassPipeline.drawOverFrame(target, onto == null ? UISurface.currentTarget() : onto, target.getDepthTextureId(), bloomOverFrame);
    }

    /** Whether it goes over the finished frame and nobody else draws there. */
    static boolean isAloneOverFrame() {
        return submitted && !inside && PackScene.waiting() == 1;
    }

    /** @param copy of the finished frame, for it to go there instead */
    static void redirect(@Nullable RenderTarget copy) {
        onto = copy;
    }

    /** The level is rendered, or was broken off: the next one starts a layer of its own. */
    static void endLevel() {
        started = false;
        submitted = false;
        packDepth = 0;
        onto = null;
        HELD.clear();
        StackedDistortion.endLevel();
    }

    static void endFrame() {
        endLevel();
        if (target == null || ++idleFrames <= IDLE_FRAMES) return;
        int bound = GlStateManager.getBoundFramebuffer();
        release();
        StackedDistortion.release();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    static void release() {
        endLevel();
        if (target != null) target.destroyBuffers();
        target = null;
    }
}
