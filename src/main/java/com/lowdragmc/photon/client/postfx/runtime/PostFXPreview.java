package com.lowdragmc.photon.client.postfx.runtime;

import com.lowdragmc.lowdraglib2.gui.texture.GuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.render.PhotonFullscreenPass;
import com.lowdragmc.photon.client.render.PhotonTextureCopy;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.GpuFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * The render-graph editor's off-screen preview: a clean copy of the scene as the effect chain receives
 * it, plus one effect run over that copy, drawn into the editor panel.
 *
 * <p><b>Pull-based.</b> A visible preview panel calls {@link #requestPreview} every frame it draws; the
 * chain then fills the capture on its next run, and {@link #processPending()} renders the effect. Nothing
 * is copied or rendered while no preview is open.</p>
 *
 * <p><b>Phase split (mandatory, same as {@code MaterialPreviewRenderer}).</b> GUI drawing happens INSIDE
 * an open render pass, where creating a pass or uploading a texture throws. So the panel only records a
 * request and blits the last result; every GPU step runs from {@link #processPending()} at
 * {@code RenderFrameEvent.Pre}.</p>
 *
 * <p>The preview runs its effect against a clean scene with no CustomMask, so a mask-reading effect
 * shows the unmodified capture — masks only exist while the frame's flagged emitters render.</p>
 */
public final class PostFXPreview {

    private static long requestFrame = Long.MIN_VALUE;
    /** The clean scene as the chain received it (color + depth), refreshed while a preview is open. */
    @Nullable
    private static PostFXTargetPool.Target colorCapture;
    private static final PhotonTextureCopy DEPTH_CAPTURE = new PhotonTextureCopy("Photon postfx preview depth");

    /** What the panel asked to preview this frame — consumed by {@link #processPending()}. */
    private record Request(CompiledEffect effect, Map<String, Object> params) {}

    @Nullable
    private static Request pending;
    /** The rendered preview, registered so the GUI can blit it by {@link Identifier}. */
    @Nullable
    private static Result result;
    /** A result a size change replaced: released at the next {@link #processPending()}. 26.2 extracts the GUI before
     *  {@code RenderFrameEvent.Pre}, so this frame's draw list still holds its view. Each result gets its own
     *  {@link Identifier} for the same reason: re-registering one closes the texture it replaces on the spot. */
    @Nullable
    private static Result retired;
    private static int resultSeq;

    private record Result(TextureResources texture, Identifier id, int width, int height) {
        void close() {
            Minecraft.getInstance().getTextureManager().release(id);
            texture.close();
        }
    }

    private PostFXPreview() {}

    /** Called by preview UIs each frame they draw; keeps the per-frame capture alive. */
    public static void requestCapture() {
        requestFrame = PostFXTargetPool.currentFrame();
    }

    /** Request a preview of {@code effect} at weight 1 with {@code params} — and, implicitly, the
     *  capture it runs over. */
    public static void requestPreview(CompiledEffect effect, Map<String, Object> params) {
        requestCapture();
        pending = new Request(effect, params);
    }

    /** "Asked for within the last frame". Written as a comparison, NOT as
     *  {@code currentFrame - requestFrame <= 1}: that subtraction overflows against the never-asked
     *  sentinel and reports true forever, which had every world frame copying the screen. */
    private static boolean captureWanted() {
        return requestFrame >= PostFXTargetPool.currentFrame() - 1;
    }

    /** Whether a preview asked for the clean scene within the last frame. */
    public static boolean isCaptureWanted() {
        return captureWanted();
    }

    /** Copy the clean scene if a preview wants it; drop the captures once none does. */
    public static void captureIfRequested(GpuTextureView cleanScene, @Nullable GpuTextureView cleanDepth) {
        if (!captureWanted()) {
            return; // processPending runs every frame and owns the teardown
        }
        int width = cleanScene.texture().getWidth(0);
        int height = cleanScene.texture().getHeight(0);
        if (colorCapture != null && (colorCapture.width() != width || colorCapture.height() != height)) {
            releaseCaptures();
        }
        if (colorCapture == null) {
            colorCapture = PostFXTargetPool.acquire(width, height);
            if (colorCapture == null) return;
        }
        PhotonFullscreenPass.copy("Photon postfx preview capture", cleanScene, colorCapture.view());

        // outline and dof_composite read depth
        if (cleanDepth != null) DEPTH_CAPTURE.copyOf(cleanDepth);
    }

    /** Run the requested effect over the capture. {@code RenderFrameEvent.Pre} only — no pass is open. */
    public static void processPending() {
        if (retired != null) {
            retired.close();
            retired = null;
        }
        var request = pending;
        pending = null;
        if (request == null || colorCapture == null) {
            if (!captureWanted()) releaseAll();
            return;
        }
        var inputs = RenderGraphExecutor.FrameInputs.of(colorCapture.view(), DEPTH_CAPTURE.view());
        var output = RenderGraphExecutor.execute(request.effect(), 1f, request.params(), inputs);
        // a broken or no-op effect previews the clean scene, which is more useful than a blank panel
        var shown = output != null ? output.view() : colorCapture.view();
        publish(shown, colorCapture.width(), colorCapture.height());
        PostFXTargetPool.release(output);
    }

    /** Copy {@code view} into the GUI-visible preview texture, (re)allocating it on a size change. */
    private static void publish(GpuTextureView view, int width, int height) {
        if (result != null && (result.width() != width || result.height() != height)) {
            retired = result;
            result = null;
        }
        if (result == null) {
            var device = RenderSystem.getDevice();
            var color = device.createTexture(() -> "Photon postfx preview",
                    GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                    GpuFormat.RGBA8_UNORM, width, height, 1, 1);
            var texture = new TextureResources(color, device.createTextureView(color),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            var id = Photon.id("postfx_preview/" + resultSeq++);
            Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
            result = new Result(texture, id, width, height);
        }
        PhotonFullscreenPass.copy("Photon postfx preview", view, result.texture().textureView());
    }

    /**
     * The last rendered preview, aspect-fit into the drawn rect, or null when there is none yet. The
     * capture is bottom-up like every render target, so the V axis is flipped.
     */
    @Nullable
    public static IGuiTexture previewTexture() {
        var current = result;
        if (current == null) return null;
        return GuiTexture.of((context, x, y, width, height) -> {
            if (width <= 1 || height <= 1) return;
            float aspect = (float) current.width() / current.height();
            float drawWidth = Math.min(width, height * aspect);
            float drawHeight = drawWidth / aspect;
            context.blit(GuiPipeline.TEXTURED, current.id(),
                    x + (width - drawWidth) / 2f, y + (height - drawHeight) / 2f, drawWidth, drawHeight,
                    0f, 1f, 1f, 0f, -1);
        });
    }

    private static void releaseCaptures() {
        PostFXTargetPool.release(colorCapture);
        colorCapture = null;
        DEPTH_CAPTURE.close();
    }

    private static void releaseAll() {
        releaseCaptures();
        if (result != null) {
            result.close();
            result = null;
        }
        if (retired != null) {
            retired.close();
            retired = null;
        }
    }

}
