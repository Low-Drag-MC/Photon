package com.lowdragmc.photon.client.compat.iris.internal;

import com.lowdragmc.photon.client.compat.iris.cut.TonePatches;
import com.lowdragmc.photon.core.mixins.iris.FullScreenQuadRendererAccessor;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.irisshaders.iris.gl.IrisRenderSystem;
import net.irisshaders.iris.gl.program.Program;
import net.irisshaders.iris.pathways.FullScreenQuadRenderer;
import net.irisshaders.iris.uniforms.custom.CustomUniforms;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL42;
import org.lwjgl.system.MemoryStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Draws one of the pack's own full screen passes a second time, over a square of the screen. It reads whatever
 * is in the pack's buffers now and leaves nothing behind but that square in the given texture: images it stores
 * to are stood in for by copies.
 */
final class PackReplay implements AutoCloseable {
    /** The largest image that is copied, in pixels of the screen. */
    private static final int MOST_SCREENS = 2;

    /** An image the program is given, and the copy that takes its place. */
    private record Image(int unit, int texture, int format, int width, int height, TextureCopy copy) {
        static @Nullable Image at(int unit) {
            int texture = GL30.glGetIntegeri(GL42.GL_IMAGE_BINDING_NAME, unit);
            if (texture == 0) return null;
            return new Image(unit, texture, GL30.glGetIntegeri(GL42.GL_IMAGE_BINDING_FORMAT, unit),
                    TextureCopy.parameter(texture, GL11.GL_TEXTURE_WIDTH), TextureCopy.parameter(texture, GL11.GL_TEXTURE_HEIGHT),
                    new TextureCopy());
        }

        /** The way Iris binds them. */
        void bind(int texture) {
            GL42.glBindImageTexture(unit, texture, 0, true, 0, GL15.GL_READ_WRITE, format);
        }
    }

    /** @param index which of the depth textures it is, see {@link CompositeCutRegistry#depthTexture} */
    private record DepthSampler(int location, int index) {
    }

    private final Program program;
    private final CustomUniforms uniforms;
    private final int[] drawBuffers;
    private final List<DepthSampler> depthSamplers = new ArrayList<>();
    // Iris sets them once, with the program's first use; asking makes the driver wait
    private int @Nullable [] depthUnits;
    private final List<Integer> imageLocations = new ArrayList<>();
    // the same ones as long as the pack lives, but for their size
    private @Nullable List<Image> images;
    private boolean imagesCopied;
    private int width;
    private int height;
    private int framebuffer;
    private int attached;

    /**
     * @param slot     which of the program's outputs is wanted
     * @param replaced the samplers that get a texture of the pack's own instead of what Iris has under their name
     * @throws UnsupportedOperationException if the program uses an image that cannot be stood in for, as
     *                                       {@link #draw} does if one is too much to copy every frame
     */
    PackReplay(Program program, CustomUniforms uniforms, int slot, Set<String> replaced) {
        this.program = program;
        this.uniforms = uniforms;
        this.drawBuffers = new int[slot + 1];
        Arrays.fill(drawBuffers, GL11.GL_NONE);
        drawBuffers[slot] = GL30.GL_COLOR_ATTACHMENT0;
        findInputs(program.getProgramId(), replaced);
    }

    private void findInputs(int id, Set<String> replaced) {
        try (var stack = MemoryStack.stackPush()) {
            var size = stack.mallocInt(1);
            var type = stack.mallocInt(1);
            int count = GL20.glGetProgrami(id, GL20.GL_ACTIVE_UNIFORMS);
            for (int i = 0; i < count; i++) {
                String name = GL20.glGetActiveUniform(id, i, size, type);
                int kind = type.get(0);
                int depth = kind == GL20.GL_SAMPLER_2D && !replaced.contains(name) ? depthIndex(name) : -1;
                if (depth >= 0) depthSamplers.add(new DepthSampler(GL20.glGetUniformLocation(id, name), depth));
                if (kind < GL42.GL_IMAGE_1D || kind > GL42.GL_UNSIGNED_INT_IMAGE_2D_MULTISAMPLE_ARRAY) continue;
                if (kind != GL42.GL_IMAGE_2D && kind != GL42.GL_INT_IMAGE_2D && kind != GL42.GL_UNSIGNED_INT_IMAGE_2D) {
                    throw new UnsupportedOperationException("the image " + name + " is not two-dimensional");
                }
                imageLocations.add(GL20.glGetUniformLocation(id, name));
            }
        }
    }

    /** Iris' names for them. */
    private static int depthIndex(String sampler) {
        return switch (sampler) {
            case "depthtex0", "gdepthtex" -> 0;
            case "depthtex1" -> 1;
            case "depthtex2" -> 2;
            default -> -1;
        };
    }

    /** The first of the depth textures it reads, or -1. */
    int depth() {
        return depthSamplers.stream().mapToInt(DepthSampler::index).min().orElse(-1);
    }

    /** Before the draws of one moment of the chain, for a pass of this size. */
    void begin(int width, int height) {
        if (width != this.width || height != this.height) forgetImages();
        this.width = width;
        this.height = height;
        // what the pack has stored since the last ones counts
        imagesCopied = false;
    }

    /**
     * Over the square of {@link TonePatches#SIZE} whose lower left pixel is given.
     *
     * @param depth what it reads instead of the scene's depth, or 0
     */
    void draw(int texture, int x, int y, int depth) {
        if (framebuffer == 0) framebuffer = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        if (attached != texture) attach(texture);
        GL20.glDrawBuffers(drawBuffers);
        RenderSystem.viewport(0, 0, width, height);
        RenderSystem.enableScissor(x, y, TonePatches.SIZE, TonePatches.SIZE);
        RenderSystem.disableBlend();
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);

        program.use();
        uniforms.push(program);
        try {
            if (depth != 0) replaceDepth(depth);
            shieldImages();
            ((FullScreenQuadRendererAccessor) (Object) FullScreenQuadRenderer.INSTANCE).photon$quad().bind();
            FullScreenQuadRenderer.INSTANCE.renderQuad();
        } finally {
            if (images != null) images.forEach(image -> image.bind(image.texture));
            Program.unbind();
            RenderSystem.disableScissor();
        }
    }

    /** Lets go of the pack's texture, which must not live on in here once the pack is gone. */
    void end() {
        if (attached == 0) return;
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        attach(0);
    }

    private void attach(int texture) {
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
        attached = texture;
    }

    /** For the program in use: every use binds the pack's own again. */
    private void replaceDepth(int texture) {
        if (depthUnits == null) {
            depthUnits = depthSamplers.stream().mapToInt(sampler -> GL20.glGetUniformi(program.getProgramId(), sampler.location)).toArray();
        }
        // the way Iris binds them, which not on every driver goes through the game's record of what is bound
        for (int unit : depthUnits) IrisRenderSystem.bindTextureToUnit(GL11.GL_TEXTURE_2D, unit, texture);
    }

    /** Puts copies under the images of the program in use. */
    private void shieldImages() {
        if (images == null) {
            images = new ArrayList<>();
            for (int location : imageLocations) {
                var image = Image.at(GL20.glGetUniformi(program.getProgramId(), location));
                if (image == null) continue;
                images.add(image);
                if ((long) image.width * image.height > (long) MOST_SCREENS * width * height) {
                    throw new UnsupportedOperationException("an image of %d x %d is too large to copy".formatted(image.width, image.height));
                }
            }
        }
        for (var image : images) {
            image.bind(imagesCopied ? image.copy.texture() : image.copy.take(image.texture, 0, 0, image.width, image.height));
        }
        imagesCopied = true;
    }

    /** Frees the copies, which are made again when they are needed. */
    void forgetImages() {
        if (images != null) images.forEach(image -> image.copy.close());
        images = null;
    }

    @Override
    public void close() {
        if (framebuffer != 0) GlStateManager._glDeleteFramebuffers(framebuffer);
        framebuffer = attached = 0;
        forgetImages();
    }
}
