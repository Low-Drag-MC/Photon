package com.lowdragmc.photon.client.render;

import com.lowdragmc.photon.Photon;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The OIT composite when Photon's FX are in it and bloom. Vanilla resolves the sum onto the 8-bit main target in the
 * last subpass of its OIT pass, clamping the overbright colour Photon's bloom needs, and lets the pass drop what it
 * resolved. Then the pass is opened to keep it ({@link #open}), vanilla's composite is skipped ({@link #takesOver}), and
 * past the pass the same composite draws into Photon's HDR target, which is bloomed and copied back ({@link #finish}).
 * Render thread.
 */
public final class PhotonOitComposite {

    private static final RenderPassLayout.Subpass VANILLA = RenderPassLayouts.OIT_COMPOSITE_SUBPASS;
    /** The composite's input attachments, in the order of its subpass's. */
    private static final List<String> INPUTS = List.of("DepthBoundsSampler", "AccumulateSampler", "Bins0", "Bins1");
    private static final RenderPassLayout HDR = layout(PhotonPipelines.HDR_FORMAT);

    /** The OIT pass under way, its sum kept for {@link #finish}; null when vanilla resolves it. */
    @Nullable
    private static RenderPassDescriptor kept;
    private static boolean tookOver;
    private static boolean reported;

    private PhotonOitComposite() {
    }

    /** Vanilla's composite subpass as a pass of its own: colour, depth, then what it reads. */
    private static RenderPassLayout layout(GpuFormat color) {
        var formats = VANILLA.renderPassLayout().attachmentFormats();
        var builder = RenderPassLayout.builder("Photon OIT composite " + color);
        var subpass = builder.withSubpass("Composite");
        subpass.withColorAttachment(builder.withAttachment(color));
        subpass.withDepthAttachment(builder.withAttachment(formats.get(VANILLA.depthStencilAttachment())));
        for (byte input : VANILLA.inputAttachments()) {
            subpass.withInputAttachment(builder.withAttachment(formats.get(input)));
        }
        return builder.build();
    }

    /** Compiles the composite ahead of the first frame that blooms its OIT draws. */
    public static void preload() {
        PhotonPipelines.compile(RenderPipelines.OIT_COMPOSITE, HDR);
    }

    /** {@code vanilla}, the pass {@code view}'s OIT draws in, keeping what the composite reads when they bloom. */
    public static RenderPassDescriptor open(PhotonFrameSeams.View view, RenderPassDescriptor vanilla) {
        discard();
        if (!view.bloomsOit() || PhotonPipelines.compiled(RenderPipelines.OIT_COMPOSITE, HDR) == null) {
            return vanilla;
        }
        var attachments = new ArrayList<>(vanilla.attachments());
        for (byte input : VANILLA.inputAttachments()) {
            var attachment = attachments.get(input);
            attachments.set(input, new RenderPassDescriptor.Attachment(attachment.textureView(), attachment.load(), true,
                    attachment.clearValue()));
        }
        kept = new RenderPassDescriptor(vanilla.label(), vanilla.layout(), attachments, vanilla.renderArea());
        return kept;
    }

    /** The phases are down and the composite is next: whether it is Photon's, and vanilla's draw is to be skipped. */
    public static boolean takesOver() {
        tookOver = kept != null && PhotonOit.drew();
        return tookOver;
    }

    /** The OIT pass has closed: resolves and blooms the sum it kept, if the composite was taken over. */
    public static void finish() {
        var pass = tookOver ? kept : null;
        discard();
        if (pass == null) {
            return;
        }
        var color = view(pass, VANILLA.colorAttachments().getByte(0));
        PhotonRenderStats.gpuBegin(null);
        try {
            var target = PhotonDrawTarget.acquire(color.getWidth(0), color.getHeight(0));
            target.copyFrom(color);
            resolve(pass, target.view(), HDR);
            PhotonBloom.acquire(color.getWidth(0), color.getHeight(0)).run(target.view());
            target.compositeTo(color);
            PhotonOit.noteComposited();
        } catch (RuntimeException e) {
            if (!reported) {
                reported = true;
                Photon.LOGGER.error("Photon's OIT composite failed; the frame is resolved without its bloom", e);
            }
            // the main target is only written last
            PhotonFrameSeams.guarded(() -> resolve(pass, color, layout(color.texture().getFormat())));
        } finally {
            PhotonRenderStats.gpuEnd(null);
        }
    }

    /** Forgets the view under way. */
    static void discard() {
        kept = null;
        tookOver = false;
    }

    private static void resolve(RenderPassDescriptor kept, GpuTextureView color, RenderPassLayout layout) {
        var descriptor = RenderPassDescriptor.builder(layout);
        descriptor.withAttachment(color);
        descriptor.withAttachment(view(kept, VANILLA.depthStencilAttachment()));
        var inputs = VANILLA.inputAttachments();
        for (byte input : inputs) {
            descriptor.withAttachment(view(kept, input));
        }
        var pipeline = PhotonPipelines.compiled(RenderPipelines.OIT_COMPOSITE, layout);
        if (pipeline == null) {
            throw new IllegalStateException("vanilla's OIT composite does not compile for " + layout.name());
        }
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(descriptor.build())) {
            RenderSystem.bindDefaultUniforms(pass);
            for (int i = 0; i < inputs.size(); i++) {
                pass.setUniform(INPUTS.get(i), view(kept, inputs.getByte(i)));
            }
            pass.setPipeline(pipeline);
            pass.draw(3, 1, 0, 0);
        }
    }

    private static GpuTextureView view(RenderPassDescriptor pass, int attachment) {
        return pass.attachments().get(attachment).textureView();
    }
}
